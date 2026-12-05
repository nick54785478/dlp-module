package com.dlp.infrastructure.engine.detection.dictionary;

import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.engine.shared.DetectionMatch;
import com.dlp.infrastructure.engine.shared.DictionaryKeywordSpec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.ahocorasick.trie.Emit;
import org.ahocorasick.trie.Trie;

/**
 * L1 多關鍵字敏感詞典偵測引擎（Aho-Corasick 自動機）。
 * <p>
 * 以線性時間複雜度 {@code O(N + M + Z)} 一次掃描待檢文本並同時比對大量企業機密等級標記、
 * 內部專案代號與敏感黑名單詞彙（不分英文大小寫且自動排除重疊子詞，優先保留最長詞彙）。
 * 本引擎專司純粹詞典偵測並輸出 {@link DetectionMatch}，不耦合遮罩引擎；去敏證據由
 * {@code infrastructure/adapter} 統一協調組裝。
 */
public class AhoCorasickDictionaryEngine {

    /**
     * 本偵測器識別名稱（寫入命中明細便於日後誤報歸因）
     */
    public static final String DETECTOR_NAME = "dictionary-aho-corasick";

    /**
     * 全域詞典引擎開關；設為 {@code false} 時 {@link #scan(String)} 直接短路回傳空清單
     */
    private final boolean enabled;

    /**
     * 預設命中信心分數（0.0 ~ 1.0）；當命中詞彙於 {@link #keywordScores} 查無專屬權重時作為保底分數
     */
    private final double defaultScore;

    /**
     * 關鍵字風險權重對照表（不可變 Map）；鍵為轉小寫正規化後的敏感詞，值為對應信心分數（同詞重複時取較高分）
     */
    private final Map<String, Double> keywordScores;

    /**
     * 啟動期預編譯完成的不可變 Aho-Corasick 前綴樹自動機（支援單趟線性掃描、忽略大小寫與最長不重疊匹配）；
     * 若詞庫為空則為 {@code null}
     */
    private final Trie trie;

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
        this.keywordScores = Map.copyOf(scoreMap);
        this.trie = scoreMap.isEmpty() ? null : builder.build();
    }

    /**
     * 掃描純文字內容並回傳所有命中的敏感詞典純命中結果。
     * <p>
     * <strong>執行步驟</strong>：
     * <ol>
     *   <li><strong>前置短路防護</strong>：若引擎停用、詞典未編譯或文本為空，直接回傳空清單不耗用運算資源。</li>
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
        // 步驟 1：引擎停用、無有效詞庫或輸入為空時直接短路放行
        if (!enabled || trie == null || content == null || content.isEmpty()) {
            return List.of();
        }

        // 步驟 2：透過 Aho-Corasick 自動機單趟掃描全文，一次找出所有不重疊之最長命中詞彙
        Collection<Emit> emits = trie.parseText(content);
        if (emits.isEmpty()) {
            return List.of();
        }

        // 步驟 3：逐筆將命中事件轉換為純 DetectionMatch（後續交由 adapter 層統一產出零明文證據）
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
            double score = keywordScores.getOrDefault(emit.getKeyword().toLowerCase(Locale.ROOT), defaultScore);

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
     * 取得已載入自動機之不重複敏感詞彙數量。
     *
     * @return 詞彙總數
     */
    public int keywordCount() {
        return keywordScores.size();
    }
}
