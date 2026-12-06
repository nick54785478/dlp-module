package com.dlp.infrastructure.engine.detection.dictionary;

import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.engine.detection.dictionary.model.DictionaryKeywordSpec;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.ahocorasick.trie.Emit;
import org.ahocorasick.trie.Trie;

/**
 * L1 多關鍵字敏感詞典偵測引擎（Aho-Corasick 自動機 + 無鎖 Copy-on-Write 熱重載）。
 * <p>
 * 以線性時間複雜度 {@code O(N + M + Z)} 一次掃描待檢文本並同時比對大量企業機密等級標記、
 * 內部專案代號與敏感黑名單詞彙（不分英文大小寫且自動排除重疊子詞，優先保留最長詞彙）。
 * 執行期透過 {@link AtomicReference} 持有不可變 {@link DictionarySnapshot}，
 * 當管理端透過 API 新增、停用或刪除敏感詞彙時，透過 {@link #reload(List)} 於背景建構新自動機並原子切換，
 * 確保高併發掃描零鎖競爭且免重啟即時生效。本引擎專司純粹詞典偵測並輸出 {@link DetectionMatch}，
 * 不耦合遮罩引擎；去敏證據由 {@code infrastructure/adapter} 統一協調組裝。
 */
public class AhoCorasickDictionaryEngine {

    /**
     * 本偵測器識別名稱（寫入命中明細便於日後誤報歸因）
     */
    public static final String DETECTOR_NAME = "dictionary-aho-corasick";

    /**
     * 不可變之詞典自動機快照（搭配 {@link AtomicReference} 達成無鎖讀取與原子熱切換）。
     *
     * @param trie          預編譯完成的 Aho-Corasick 前綴樹自動機（空詞庫時為 {@code null}）
     * @param keywordScores 轉小寫正規化後的關鍵字風險權重不可變對照表
     */
    private record DictionarySnapshot(Trie trie, Map<String, Double> keywordScores) {
    }

    /**
     * 全域詞典引擎開關；設為 {@code false} 時 {@link #scan(String)} 直接短路回傳空清單
     */
    private final boolean enabled;

    /**
     * 預設命中信心分數（0.0 ~ 1.0）；當命中詞彙於快照權重表查無專屬權重時作為保底分數
     */
    private final double defaultScore;

    /**
     * 執行期無鎖讀取之不可變詞典快照參考
     */
    private final AtomicReference<DictionarySnapshot> snapshotRef;

    /**
     * 建立並預編譯 Aho-Corasick 敏感詞典偵測引擎。
     *
     * @param enabled      是否啟用詞典引擎
     * @param defaultScore 預設命中信心分數（0.0 ~ 1.0）
     * @param keywordSpecs 欲編譯之敏感關鍵字規格清單
     */
    public AhoCorasickDictionaryEngine(
            boolean enabled,
            double defaultScore,
            List<DictionaryKeywordSpec> keywordSpecs
    ) {
        if (Double.isNaN(defaultScore) || defaultScore < 0.0 || defaultScore > 1.0) {
            throw new IllegalArgumentException("defaultScore must be between 0.0 and 1.0");
        }
        this.enabled = enabled;
        this.defaultScore = defaultScore;
        this.snapshotRef = new AtomicReference<>(buildSnapshot(keywordSpecs));
    }

    /**
     * 於背景重新編譯 Aho-Corasick 自動機並以無鎖原子方式切換線上快照。
     * <p>
     * 既有進行中之掃描會安全地於舊快照上執行完畢，新請求則立即使用最新詞典快照。
     *
     * @param keywordSpecs 最新啟用中之敏感關鍵字規格清單（傳入 {@code null} 或空清單將切換為空快照）
     */
    public void reload(List<DictionaryKeywordSpec> keywordSpecs) {
        snapshotRef.set(buildSnapshot(keywordSpecs));
    }

    /**
     * 掃描純文字內容並回傳所有命中的敏感詞典純命中結果。
     * <p>
     * <strong>執行步驟</strong>：
     * <ol>
     *   <li><strong>無鎖快照擷取與短路防護</strong>：自 {@link AtomicReference} 擷取不可變快照；
     *       若引擎停用、詞典未編譯或文本為空，直接回傳空清單不耗用運算資源。</li>
     *   <li><strong>單趟自動機比對</strong>：以預編譯 {@link Trie} 一次走完文本（{@code O(N + M + Z)}），
     *       不分英文大小寫且自動去除重疊子詞（保留最長關鍵字）。</li>
     *   <li><strong>區間轉換與查分</strong>：將套件回傳之閉區間 {@code [start, end]} 轉為系統統一的半開區間
     *       {@code [start, end + 1)}，並依小寫正規化鍵值查找對應風險權重分數，組裝為純粹的 {@link DetectionMatch}。</li>
     * </ol>
     *
     * @param content 待掃描純文字內容
     * @return 敏感詞典純命中清單（包含精準半開區間與信心分數）
     */
    public List<DetectionMatch> scan(String content) {
        // 步驟 1：擷取當前不可變快照；引擎停用、無有效詞庫或輸入為空時直接短路放行
        DictionarySnapshot snapshot = snapshotRef.get();
        if (!enabled || snapshot.trie() == null || content == null || content.isEmpty()) {
            return List.of();
        }

        // 步驟 2：透過 Aho-Corasick 自動機單趟掃描全文，一次找出所有不重疊之最長命中詞彙
        Collection<Emit> emits = snapshot.trie().parseText(content);
        if (emits.isEmpty()) {
            return List.of();
        }

        // 步驟 3：逐筆將命中事件轉換為純 DetectionMatch（後續交由 adapter 層統一產出零明文證據）
        Map<String, Double> scores = snapshot.keywordScores();
        List<DetectionMatch> matches = new ArrayList<>(emits.size());
        for (Emit emit : emits) {
            int start = emit.getStart();
            // Aho-Corasick Emit.getEnd() 為閉區間（inclusive），須 +1 轉為系統統一之半開區間 [start, end) 以對齊遮罩索引
            int end = emit.getEnd() + 1;
            // 防禦性邊界檢查，避免異常索引造成後續擷取越界
            if (start < 0 || end > content.length() || end <= start) {
                continue;
            }

            // 以小寫正規化後的關鍵字查找對應信心分數；若無獨立權重則退回 defaultScore
            double score = scores.getOrDefault(emit.getKeyword().toLowerCase(Locale.ROOT), defaultScore);

            matches.add(new DetectionMatch(
                    SensitivityType.CUSTOM_KEYWORD,
                    new TextSpan(start, end),
                    new ConfidenceScore(score),
                    DETECTOR_NAME
            ));
        }
        return matches;
    }

    /**
     * 取得目前線上快照中生效之不重複敏感詞彙數量。
     *
     * @return 詞彙總數
     */
    public int keywordCount() {
        return snapshotRef.get().keywordScores().size();
    }

    /**
     * 依據關鍵字規格清單建構全新不可變之 {@link DictionarySnapshot}（重複詞彙保留較高風險分數）。
     *
     * @param keywordSpecs 敏感關鍵字規格清單
     * @return 新建構之不可變自動機快照
     */
    private static DictionarySnapshot buildSnapshot(List<DictionaryKeywordSpec> keywordSpecs) {
        Map<String, Double> scoreMap = new HashMap<>();
        Trie.TrieBuilder builder = Trie.builder().ignoreCase().ignoreOverlaps();
        if (keywordSpecs != null) {
            for (DictionaryKeywordSpec spec : keywordSpecs) {
                if (spec == null) {
                    continue;
                }
                String normalized = spec.keyword().toLowerCase(Locale.ROOT);
                // 若同一關鍵字重複設定，保留較高風險分數以避免低估風險
                scoreMap.merge(normalized, spec.confidenceScore(), Math::max);
                builder.addKeyword(spec.keyword());
            }
        }
        Trie compiledTrie = scoreMap.isEmpty() ? null : builder.build();
        return new DictionarySnapshot(compiledTrie, Map.copyOf(scoreMap));
    }
}
