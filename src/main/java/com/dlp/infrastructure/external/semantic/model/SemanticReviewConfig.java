package com.dlp.infrastructure.external.semantic.model;

import java.util.Objects;

/**
 * L2 本地端 Ollama 語意風險複檢不可變組態規格（Pure Data Carrier）。
 * <p>
 * 封裝本地 Ollama 服務位址、模型名稱、請求逾時上限、最大送檢字元數、最低信心分數門檻、
 * 推論溫度與失敗降級策略，供 {@code OllamaSemanticReviewClient} 與 {@code SemanticReviewerAdapter} 使用。
 *
 * @param enabled         是否啟用語意複檢引擎
 * @param baseUrl         本機或內網 Ollama 服務基底位址（例如 {@code http://localhost:11434}）
 * @param model           本地已拉取之語言模型名稱（例如 {@code qwen2.5:3b}）
 * @param timeoutMs       單次推論 HTTP 逾時毫秒數（須 >= 100）
 * @param maxInputChars   送交模型複檢之最大文本字元數（超過自動截斷，須 >= 64）
 * @param minConfidence   認定為機敏語意風險之最低信心分數（0.0 ~ 1.0）
 * @param temperature     模型採樣溫度（建議 {@code 0.0} 確保判定穩定可重現）
 * @param failureStrategy 連線失敗、逾時或回應非法 JSON 時之處理策略
 */
public record SemanticReviewConfig(
        boolean enabled,
        String baseUrl,
        String model,
        long timeoutMs,
        int maxInputChars,
        double minConfidence,
        double temperature,
        FailureStrategy failureStrategy
) {

    /**
     * L2 語意複檢服務不可達、逾時或回應無法解析時之失敗處理策略。
     */
    public enum FailureStrategy {
        /** 記錄警告日誌並安全降級回傳空清單，由 L1 確定性規則維持系統高可用（預設） */
        DEGRADE_SKIP,
        /** 回報高風險阻斷訊號（0.95），防止外部 AI 閘道因推論服務中斷而靜默放行機密 */
        FAIL_CLOSED_BLOCK
    }

    /**
     * 建立不可變語意複檢組態並檢核所有數值邊界。
     */
    public SemanticReviewConfig {
        baseUrl = normalizeBaseUrl(baseUrl);
        model = (model == null || model.isBlank()) ? "qwen2.5:3b" : model.trim();
        if (timeoutMs < 100L) {
            throw new IllegalArgumentException("timeoutMs must be >= 100");
        }
        if (maxInputChars < 64) {
            throw new IllegalArgumentException("maxInputChars must be >= 64");
        }
        if (Double.isNaN(minConfidence) || minConfidence < 0.0 || minConfidence > 1.0) {
            throw new IllegalArgumentException("minConfidence must be between 0.0 and 1.0");
        }
        if (Double.isNaN(temperature) || temperature < 0.0 || temperature > 2.0) {
            throw new IllegalArgumentException("temperature must be between 0.0 and 2.0");
        }
        failureStrategy = Objects.requireNonNullElse(failureStrategy, FailureStrategy.DEGRADE_SKIP);
    }

    private static String normalizeBaseUrl(String raw) {
        String effective = (raw == null || raw.isBlank()) ? "http://localhost:11434" : raw.trim();
        while (effective.endsWith("/")) {
            effective = effective.substring(0, effective.length() - 1);
        }
        return effective;
    }
}
