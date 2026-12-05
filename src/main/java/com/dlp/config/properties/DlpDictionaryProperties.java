package com.dlp.config.properties;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * L1 敏感詞典偵測外部化屬性配置（Configuration Layer）。
 * <p>
 * 綁定 {@code dlp.dictionary.*} 設定，支援透過 {@code application.yml} 或環境變數
 * 彈性維護企業機密等級標記、內部專案代號與自訂關鍵字信心分數，無需改動程式碼。
 */
@ConfigurationProperties(prefix = "dlp.dictionary")
public class DlpDictionaryProperties {

    /**
     * 是否啟用 Aho-Corasick 敏感詞典偵測引擎
     */
    private boolean enabled = true;

    /**
     * 一般敏感關鍵字之預設信心分數（0.0 ~ 1.0）
     */
    private double defaultScore = 0.75;

    /**
     * 預設敏感關鍵字清單（套用 {@link #defaultScore}）
     */
    private List<String> keywords = new ArrayList<>(List.of(
            "僅供內部使用",
            "內部機密",
            "公司機密",
            "INTERNAL USE ONLY",
            "CONFIDENTIAL"
    ));

    /**
     * 具獨立高風險分數之機密標記或專案代號對照表（鍵：關鍵字，值：0.0 ~ 1.0 信心分數）
     */
    private Map<String, Double> weightedKeywords = new LinkedHashMap<>(Map.of(
            "極機密", 0.95,
            "最高機密", 0.95,
            "絕密", 0.95,
            "STRICTLY CONFIDENTIAL", 0.95,
            "TOP SECRET", 0.95
    ));

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public double getDefaultScore() {
        return defaultScore;
    }

    public void setDefaultScore(double defaultScore) {
        this.defaultScore = defaultScore;
    }

    public List<String> getKeywords() {
        return keywords;
    }

    public void setKeywords(List<String> keywords) {
        this.keywords = keywords == null ? new ArrayList<>() : new ArrayList<>(keywords);
    }

    public Map<String, Double> getWeightedKeywords() {
        return weightedKeywords;
    }

    public void setWeightedKeywords(Map<String, Double> weightedKeywords) {
        this.weightedKeywords = weightedKeywords == null ? new LinkedHashMap<>() : new LinkedHashMap<>(weightedKeywords);
    }
}
