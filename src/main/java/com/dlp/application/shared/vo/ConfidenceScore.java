package com.dlp.application.shared.vo;

/**
 * 偵測信心分數值物件（Value Object）。
 * <p>
 * 封裝三段式防誤報驗證（格式初篩、演算法校驗、上下文加權）後的綜合信心值，
 * 有效區間為 {@code 0.0}（完全不確信）至 {@code 1.0}（高度確信）。
 *
 * @param value 信心分數數值（0.0 ~ 1.0）
 */
public record ConfidenceScore(double value) {

    /**
     * 建立信心分數並驗證範圍介於 0.0 至 1.0。
     *
     * @param value 信心分數數值
     * @throws IllegalArgumentException 當分數超出 [0.0, 1.0] 範圍或為 NaN 時拋出
     */
    public ConfidenceScore {
        if (Double.isNaN(value) || value < 0.0 || value > 1.0) {
            throw new IllegalArgumentException("ConfidenceScore must be between 0.0 and 1.0");
        }
    }
}
