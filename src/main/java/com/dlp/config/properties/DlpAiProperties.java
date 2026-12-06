package com.dlp.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * L2 本地／外部 AI 進階偵測功能總開關屬性配置（Configuration Layer）。
 * <p>
 * 綁定 {@code dlp.ai.*} 設定（預設 {@code dlp.ai.enabled = false}）。
 * 當此總旗標為 {@code false} 時，即使個別子開關（如 {@code dlp.ner.enabled} 或
 * {@code dlp.semantic.enabled}）為 {@code true}，系統仍強制停用全部 L2／外部 AI 元件、
 * 不載入原生 ONNX 函式庫亦不建立 Ollama 連線，全面回退零負擔純 L1 模式。
 */
@ConfigurationProperties(prefix = "dlp.ai")
public class DlpAiProperties {

    /** 是否允許啟用 L2 本地／外部 AI 相關偵測功能（總開關，預設 false） */
    private boolean enabled = false;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
