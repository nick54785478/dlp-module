package com.dlp.infrastructure.engine.detection.dictionary;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.ahocorasick.trie.Emit;
import org.ahocorasick.trie.Trie;

/**
 * L1 多關鍵字敏感詞典偵測引擎（Aho-Corasick 自動機）。
 * <p>
 * 以線性時間複雜度 {@code O(N + M + Z)} 一次掃描待檢文本並同時比對大量企業機密等級標記、
 * 內部專案代號與敏感黑名單詞彙（不分英文大小寫且自動排除重疊子詞，優先保留最長詞彙）。
 * 每筆命中皆即時產出不含原始明文之去敏證據片段，嚴守零明文稽核原則。
 */
public class AhoCorasickDictionaryEngine {

    /**
     * 本偵測器識別名稱（寫入命中明細便於日後誤報歸因）
     */
    public static final String DETECTOR_NAME = "dictionary-aho-corasick";

    private final boolean enabled;
    private final double defaultScore;
    private final DataMaskingEngine dataMaskingEngine;
    private final Map<String, Double> keywordScores;
    private final Trie trie;

    /**
     * 建立並預編譯 Aho-Corasick 敏感詞典偵測引擎。
     *
     * @param enabled           是否啟用詞典引擎
     * @param defaultScore      預設命中信心分數（0.0 ~ 1.0）
     * @param keywordSpecs      欲編譯之敏感關鍵字規格清單
     * @param dataMaskingEngine 無金鑰去敏遮罩引擎（供產出安全 {@code maskedSnippet}）
     */
    public AhoCorasickDictionaryEngine(
            boolean enabled,
            double defaultScore,
            List<DictionaryKeywordSpec> keywordSpecs,
            DataMaskingEngine dataMaskingEngine
    ) {
        if (Double.isNaN(defaultScore) || defaultScore < 0.0 || defaultScore > 1.0) {
            throw new IllegalArgumentException("defaultScore must be between 0.0 and 1.0");
        }
        this.enabled = enabled;
        this.defaultScore = defaultScore;
        this.dataMaskingEngine = Objects.requireNonNull(dataMaskingEngine, "dataMaskingEngine must not be null");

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
     * 掃描純文字內容並回傳所有命中的敏感詞典項目。
     *
     * @param content 待掃描純文字內容
     * @return 敏感詞典命中明細清單（包含精準半開區間、信心分數與去敏證據片段）
     */
    public List<DetectionFindingGottenResult> scan(String content) {
        if (!enabled || trie == null || content == null || content.isEmpty()) {
            return List.of();
        }
        Collection<Emit> emits = trie.parseText(content);
        if (emits.isEmpty()) {
            return List.of();
        }

        List<DetectionFindingGottenResult> findings = new ArrayList<>(emits.size());
        for (Emit emit : emits) {
            int start = emit.getStart();
            // Aho-Corasick Emit.getEnd() 為包含結尾（inclusive），須 +1 轉為系統統一之半開區間 [start, end)
            int end = emit.getEnd() + 1;
            if (start < 0 || end > content.length() || end <= start) {
                continue;
            }
            String matchedText = content.substring(start, end);
            double score = keywordScores.getOrDefault(emit.getKeyword().toLowerCase(Locale.ROOT), defaultScore);
            String maskedSnippet = SensitivityType.CUSTOM_KEYWORD.name()
                    + ":" + dataMaskingEngine.maskSegment(matchedText, MaskingMode.PARTIAL_MASK);

            findings.add(new DetectionFindingGottenResult(
                    SensitivityType.CUSTOM_KEYWORD,
                    new TextSpan(start, end),
                    new ConfidenceScore(score),
                    DETECTOR_NAME,
                    maskedSnippet
            ));
        }
        return findings;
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
