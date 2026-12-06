package com.dlp.infrastructure.engine.detection.dictionary.model;

/**
 * 敏感詞典單筆關鍵字規格（Pure Data Carrier）。
 * <p>
 * 封裝欲納入 Aho-Corasick 自動機的單筆企業機敏關鍵字與其對應信心分數，
 * 允許針對「極機密／專案代號」與「僅供內部使用」配置差異化的風險權重。
 *
 * @param keyword         敏感關鍵字（不可為空白）
 * @param confidenceScore 命中該關鍵字時的信心分數（0.0 ~ 1.0）
 */
public record DictionaryKeywordSpec(
        String keyword,
        double confidenceScore
) {

    /**
     * 建立關鍵字規格並驗證內容非空白與分數範圍有效。
     *
     * @param keyword         敏感關鍵字
     * @param confidenceScore 信心分數（0.0 ~ 1.0）
     * @throws IllegalArgumentException 當關鍵字空白或分數超出 [0.0, 1.0] 時拋出
     */
    public DictionaryKeywordSpec {
        if (keyword == null || keyword.isBlank()) {
            throw new IllegalArgumentException("keyword must not be blank");
        }
        if (Double.isNaN(confidenceScore) || confidenceScore < 0.0 || confidenceScore > 1.0) {
            throw new IllegalArgumentException("confidenceScore must be between 0.0 and 1.0");
        }
        keyword = keyword.trim();
    }
}
