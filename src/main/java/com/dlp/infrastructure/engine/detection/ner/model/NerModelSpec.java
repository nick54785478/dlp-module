package com.dlp.infrastructure.engine.detection.ner.model;

import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.ner.OnnxNerDetectionEngine;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * L2 本地 ONNX NER 偵測引擎不可變模型規格（Pure Data Carrier）。
 * <p>
 * 封裝模型路徑、分詞器路徑、標籤定義檔、滑動視窗長度、最低信心門檻、CPU 推論執行緒數、
 * 缺檔降級行為與 BIO 標籤至 {@link SensitivityType} 之對照映射，供 {@link OnnxNerDetectionEngine} 使用。
 *
 * @param enabled              是否啟用本地 NER 引擎
 * @param modelPath            ONNX 模型檔路徑（{@code .onnx}）
 * @param tokenizerPath        HuggingFace 分詞器檔案路徑（{@code tokenizer.json}）
 * @param labelsPath           標籤定義檔路徑（支援 JSON 陣列、{@code id2label} 物件或 HuggingFace {@code config.json}）
 * @param maxSequenceLength    Transformer 單一視窗最大 Token 長度（預設 512）
 * @param chunkStride          長文本滑動視窗重疊 Token 數（須小於 {@code maxSequenceLength}）
 * @param minConfidence        實體辨識最低信心分數門檻（0.0 ~ 1.0）
 * @param intraOpNumThreads    ONNX Runtime 單次運算內部執行緒數（至少 1）
 * @param missingModelBehavior 找不到本地模型檔時的啟動行為（預設回退 No-op 或快速失敗）
 * @param labelMapping         NER 實體代碼（不分大小寫，例如 {@code PER}、{@code LOC}、{@code ORG}）對應至系統機敏分類
 */
public record NerModelSpec(
        boolean enabled,
        String modelPath,
        String tokenizerPath,
        String labelsPath,
        int maxSequenceLength,
        int chunkStride,
        double minConfidence,
        int intraOpNumThreads,
        MissingModelBehavior missingModelBehavior,
        Map<String, SensitivityType> labelMapping
) {

    /**
     * 啟動時找不到本地模型檔或分詞器檔案之處理策略。
     */
    public enum MissingModelBehavior {
        /** 記錄警告日誌並降級為 No-op（不阻斷純 L1 環境啟動） */
        FALLBACK_NOOP,
        /** 啟動期立即拋出例外告警（適用於嚴格要求 L2 必啟之正式環境） */
        FAIL_FAST
    }

    /**
     * 驗證 NER 模型規格參數並正規化標籤映射鍵為大寫不可變 Map。
     */
    public NerModelSpec {
        if (maxSequenceLength < 16) {
            throw new IllegalArgumentException("maxSequenceLength must be >= 16");
        }
        if (chunkStride < 0 || chunkStride >= maxSequenceLength) {
            throw new IllegalArgumentException("chunkStride must be >= 0 and < maxSequenceLength");
        }
        if (Double.isNaN(minConfidence) || minConfidence < 0.0 || minConfidence > 1.0) {
            throw new IllegalArgumentException("minConfidence must be between 0.0 and 1.0");
        }
        if (intraOpNumThreads < 1) {
            throw new IllegalArgumentException("intraOpNumThreads must be >= 1");
        }
        missingModelBehavior = Objects.requireNonNullElse(missingModelBehavior, MissingModelBehavior.FALLBACK_NOOP);
        labelMapping = normalizeMapping(labelMapping);
    }

    /**
     * 取得系統預設之常見中文／多語系 NER 標籤對照映射表。
     *
     * @return 不可變預設標籤映射表
     */
    public static Map<String, SensitivityType> defaultLabelMapping() {
        Map<String, SensitivityType> defaults = new LinkedHashMap<>();
        defaults.put("PER", SensitivityType.PERSON_NAME);
        defaults.put("PERSON", SensitivityType.PERSON_NAME);
        defaults.put("NAME", SensitivityType.PERSON_NAME);
        defaults.put("LOC", SensitivityType.ADDRESS);
        defaults.put("GPE", SensitivityType.ADDRESS);
        defaults.put("ADDR", SensitivityType.ADDRESS);
        defaults.put("ADDRESS", SensitivityType.ADDRESS);
        defaults.put("ORG", SensitivityType.ORGANIZATION);
        defaults.put("ORGANIZATION", SensitivityType.ORGANIZATION);
        defaults.put("COMPANY", SensitivityType.ORGANIZATION);
        return Collections.unmodifiableMap(defaults);
    }

    private static Map<String, SensitivityType> normalizeMapping(Map<String, SensitivityType> source) {
        if (source == null || source.isEmpty()) {
            return defaultLabelMapping();
        }
        Map<String, SensitivityType> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, SensitivityType> entry : source.entrySet()) {
            if (entry.getKey() != null && !entry.getKey().isBlank() && entry.getValue() != null) {
                normalized.put(entry.getKey().trim().toUpperCase(Locale.ROOT), entry.getValue());
            }
        }
        return Collections.unmodifiableMap(normalized);
    }
}
