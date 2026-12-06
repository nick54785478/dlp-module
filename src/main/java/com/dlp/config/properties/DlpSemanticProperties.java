package com.dlp.config.properties;

import com.dlp.infrastructure.external.semantic.model.SemanticReviewConfig.FailureStrategy;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * L2 本地端 Ollama 語意風險複檢外部化屬性配置（Configuration Layer）。
 * <p>
 * 綁定 {@code dlp.semantic.*} 設定；須同時滿足總開關 {@code dlp.ai.enabled=true} 與
 * {@code dlp.semantic.enabled=true} 時才會註冊正式語意複檢適配器。
 */
@ConfigurationProperties(prefix = "dlp.semantic")
public class DlpSemanticProperties {

    /** 是否啟用本地 Ollama 語意風險複檢子功能（預設 false） */
    private boolean enabled = false;

    /** 本機或內網 Ollama 服務基底位址（預設 http://localhost:11434） */
    private String baseUrl = "http://localhost:11434";

    /** 本地語言模型名稱（預設 qwen2.5:3b） */
    private String model = "qwen2.5:3b";

    /** 單次語意推論 HTTP 逾時毫秒數（預設 30000 ms，兼顧純 CPU 首次冷啟動載入模型耗時） */
    private long timeoutMs = 30000L;

    /** 送交模型複檢之最大文本字元數（預設 4000 字元） */
    private int maxInputChars = 4000;

    /** 認定為語意機敏風險之最低信心分數門檻（預設 0.75） */
    private double minConfidence = 0.75;

    /** 模型採樣溫度（預設 0.0 確保判定穩定） */
    private double temperature = 0.0;

    /** Ollama 不可達、逾時或回應非法 JSON 時之失敗策略（預設 DEGRADE_SKIP） */
    private FailureStrategy failureStrategy = FailureStrategy.DEGRADE_SKIP;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public long getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(long timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public int getMaxInputChars() {
        return maxInputChars;
    }

    public void setMaxInputChars(int maxInputChars) {
        this.maxInputChars = maxInputChars;
    }

    public double getMinConfidence() {
        return minConfidence;
    }

    public void setMinConfidence(double minConfidence) {
        this.minConfidence = minConfidence;
    }

    public double getTemperature() {
        return temperature;
    }

    public void setTemperature(double temperature) {
        this.temperature = temperature;
    }

    public FailureStrategy getFailureStrategy() {
        return failureStrategy;
    }

    public void setFailureStrategy(FailureStrategy failureStrategy) {
        this.failureStrategy = failureStrategy;
    }
}
