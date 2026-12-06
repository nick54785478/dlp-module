package com.dlp.infrastructure.engine.detection.ner.support;

import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.engine.detection.ner.model.TokenSpan;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Transformer BIO / BIOES 命名實體標籤解碼器（Pure Java Support）。
 * <p>
 * 負責將 ONNX Token Classification 模型輸出之原始 Logits 張量 {@code [seq_len, num_labels]}
 * 轉換為系統標準之 {@link DetectionMatch} 清單：
 * <ol>
 *   <li>對每個非特殊 Token 執行數值穩定 Softmax，取得最高機率標籤與信心分數。</li>
 *   <li>依 BIO／BIOES 規則（{@code B-}、{@code I-}、{@code E-}、{@code S-}）合併相鄰子詞（Subword）區間，
 *       並計算實體平均信心分數（對齊 HuggingFace {@code aggregation_strategy="simple"}）。</li>
 *   <li>修剪實體起訖端多餘空白並套用 {@code enabledTypes} 與 {@code minConfidence} 過濾。</li>
 *   <li>針對長文本滑動視窗重疊處執行去重，保留較高信心分數或較長區間之命中結果。</li>
 * </ol>
 */
public final class BioTagDecoder {

    private BioTagDecoder() {
    }

    /**
     * 解碼單一推論視窗的 Logits 張量為純 {@link DetectionMatch} 清單。
     *
     * @param content       原始待檢純文字內容
     * @param logits        模型輸出之二維 Logits 陣列 {@code [seq_len][num_labels]}
     * @param tokenSpans    各 Token 對應原始文本之字元區間清單
     * @param idToLabel     模型類別索引對應之 BIO 標籤清單
     * @param labelMapping  實體代碼至 {@link SensitivityType} 之映射表
     * @param enabledTypes  本次掃描啟用之非結構化機敏分類集合
     * @param minConfidence 最低輸出信心分數門檻（0.0 ~ 1.0）
     * @param detectorName  偵測器識別名稱（如 {@code ner-onnx}）
     * @return 該視窗辨識且達標之純命中清單
     */
    public static List<DetectionMatch> decodeWindow(
            String content,
            float[][] logits,
            List<TokenSpan> tokenSpans,
            List<String> idToLabel,
            Map<String, SensitivityType> labelMapping,
            Set<SensitivityType> enabledTypes,
            double minConfidence,
            String detectorName
    ) {
        if (content == null || content.isEmpty() || logits == null || tokenSpans == null || idToLabel.isEmpty()) {
            return List.of();
        }
        int steps = Math.min(logits.length, tokenSpans.size());
        List<DetectionMatch> results = new ArrayList<>();
        ActiveEntity active = null;

        for (int i = 0; i < steps; i++) {
            TokenSpan span = tokenSpans.get(i);
            if (isSkippableToken(span, content.length())) {
                active = flushEntity(active, content, enabledTypes, minConfidence, detectorName, results);
                continue;
            }
            PredictedTag prediction = predictTopTag(logits[i], idToLabel);
            ParsedBio bio = parseBioTag(prediction.label(), labelMapping);
            if (bio == null) {
                active = flushEntity(active, content, enabledTypes, minConfidence, detectorName, results);
                continue;
            }
            active = advanceState(active, bio, span, prediction.probability(), content, enabledTypes,
                    minConfidence, detectorName, results);
        }
        flushEntity(active, content, enabledTypes, minConfidence, detectorName, results);
        return results;
    }

    /**
     * 跨滑動視窗合併與去重重疊之實體命中，優先保留較高信心分數（同分時優先保留較長區間）。
     *
     * @param candidates 來自各滑動視窗的原始候選命中清單
     * @return 依出現位置排序且不重疊之最終命中清單
     */
    public static List<DetectionMatch> deduplicateOverlaps(List<DetectionMatch> candidates) {
        if (candidates == null || candidates.size() <= 1) {
            return candidates == null ? List.of() : List.copyOf(candidates);
        }
        List<DetectionMatch> ranked = new ArrayList<>(candidates);
        ranked.sort(Comparator
                .comparingDouble((DetectionMatch m) -> m.score().value()).reversed()
                .thenComparing(Comparator.comparingInt(
                        (DetectionMatch m) -> m.span().endIndex() - m.span().startIndex()).reversed())
                .thenComparingInt(m -> m.span().startIndex()));

        List<DetectionMatch> selected = new ArrayList<>();
        for (DetectionMatch candidate : ranked) {
            if (!overlapsAny(candidate, selected)) {
                selected.add(candidate);
            }
        }
        selected.sort(Comparator.comparingInt(m -> m.span().startIndex()));
        return selected;
    }

    /**
     * 針對單一 Token 之 Logits 向量執行數值穩定 Softmax 並回傳最高機率標籤與分數。
     *
     * @param tokenLogits 單一 Token 之各類別 Logits 陣列
     * @param idToLabel   類別索引對應之標籤清單
     * @return 最高機率預測標籤與信心分數
     */
    static PredictedTag predictTopTag(float[] tokenLogits, List<String> idToLabel) {
        int count = Math.min(tokenLogits.length, idToLabel.size());
        int bestIdx = 0;
        float maxLogit = tokenLogits[0];
        for (int i = 1; i < count; i++) {
            if (tokenLogits[i] > maxLogit) {
                maxLogit = tokenLogits[i];
                bestIdx = i;
            }
        }
        double sumExp = 0.0;
        for (int i = 0; i < count; i++) {
            sumExp += Math.exp(tokenLogits[i] - maxLogit);
        }
        double bestProb = sumExp > 0.0 ? 1.0 / sumExp : 0.0;
        return new PredictedTag(idToLabel.get(bestIdx), bestProb);
    }

    private static ActiveEntity advanceState(
            ActiveEntity active,
            ParsedBio bio,
            TokenSpan span,
            double probability,
            String content,
            Set<SensitivityType> enabledTypes,
            double minConfidence,
            String detectorName,
            List<DetectionMatch> out
    ) {
        if (bio.prefix() == BioPrefix.SINGLE) {
            flushEntity(active, content, enabledTypes, minConfidence, detectorName, out);
            ActiveEntity single = new ActiveEntity(bio.type(), span.startOffset(), span.endOffset(), probability);
            return flushEntity(single, content, enabledTypes, minConfidence, detectorName, out);
        }
        if (bio.prefix() == BioPrefix.BEGIN || active == null || active.type != bio.type()) {
            flushEntity(active, content, enabledTypes, minConfidence, detectorName, out);
            return new ActiveEntity(bio.type(), span.startOffset(), span.endOffset(), probability);
        }
        active.extend(span.endOffset(), probability);
        if (bio.prefix() == BioPrefix.END) {
            return flushEntity(active, content, enabledTypes, minConfidence, detectorName, out);
        }
        return active;
    }

    private static ActiveEntity flushEntity(
            ActiveEntity entity,
            String content,
            Set<SensitivityType> enabledTypes,
            double minConfidence,
            String detectorName,
            List<DetectionMatch> out
    ) {
        if (entity == null || !enabledTypes.contains(entity.type)) {
            return null;
        }
        double avgScore = roundThreeDecimals(entity.averageScore());
        if (avgScore < minConfidence) {
            return null;
        }
        TextSpan trimmedSpan = trimWhitespaceSpan(content, entity.start, entity.end);
        if (trimmedSpan != null) {
            out.add(new DetectionMatch(entity.type, trimmedSpan, new ConfidenceScore(avgScore), detectorName));
        }
        return null;
    }

    private static TextSpan trimWhitespaceSpan(String content, int start, int end) {
        int s = Math.max(0, start);
        int e = Math.min(content.length(), end);
        while (s < e && Character.isWhitespace(content.charAt(s))) {
            s++;
        }
        while (e > s && Character.isWhitespace(content.charAt(e - 1))) {
            e--;
        }
        return s < e ? new TextSpan(s, e) : null;
    }

    private static boolean isSkippableToken(TokenSpan span, int contentLength) {
        return span == null
                || span.specialToken()
                || span.startOffset() < 0
                || span.endOffset() <= span.startOffset()
                || span.endOffset() > contentLength;
    }

    private static ParsedBio parseBioTag(String rawLabel, Map<String, SensitivityType> labelMapping) {
        if (rawLabel == null || rawLabel.isBlank()) {
            return null;
        }
        String upper = rawLabel.trim().toUpperCase(Locale.ROOT);
        if ("O".equals(upper)) {
            return null;
        }
        BioPrefix prefix = BioPrefix.BEGIN;
        String entityCode = upper;
        if (upper.length() > 2 && upper.charAt(1) == '-') {
            prefix = switch (upper.charAt(0)) {
                case 'B' -> BioPrefix.BEGIN;
                case 'I' -> BioPrefix.INSIDE;
                case 'E' -> BioPrefix.END;
                case 'S' -> BioPrefix.SINGLE;
                default -> null;
            };
            if (prefix == null) {
                return null;
            }
            entityCode = upper.substring(2);
        }
        SensitivityType mapped = labelMapping.get(entityCode);
        return mapped == null ? null : new ParsedBio(prefix, mapped);
    }

    private static boolean overlapsAny(DetectionMatch candidate, List<DetectionMatch> selected) {
        int cStart = candidate.span().startIndex();
        int cEnd = candidate.span().endIndex();
        for (DetectionMatch existing : selected) {
            if (cStart < existing.span().endIndex() && existing.span().startIndex() < cEnd) {
                return true;
            }
        }
        return false;
    }

    private static double roundThreeDecimals(double value) {
        return Math.min(1.0, Math.round(value * 1000.0) / 1000.0);
    }

    record PredictedTag(String label, double probability) {
    }

    private enum BioPrefix {
        BEGIN,
        INSIDE,
        END,
        SINGLE
    }

    private record ParsedBio(BioPrefix prefix, SensitivityType type) {
    }

    private static final class ActiveEntity {
        private final SensitivityType type;
        private final int start;
        private int end;
        private double scoreSum;
        private int tokenCount;

        private ActiveEntity(SensitivityType type, int start, int end, double initialScore) {
            this.type = type;
            this.start = start;
            this.end = end;
            this.scoreSum = initialScore;
            this.tokenCount = 1;
        }

        private void extend(int newEnd, double score) {
            if (newEnd > this.end) {
                this.end = newEnd;
            }
            this.scoreSum += score;
            this.tokenCount++;
        }

        private double averageScore() {
            return tokenCount == 0 ? 0.0 : scoreSum / tokenCount;
        }
    }
}
