package com.dlp.application.shared.vo;

/**
 * 文本命中區間值物件（Value Object）。
 * <p>
 * 以半開區間 {@code [startIndex, endIndex)} 表示機敏資料於待檢文字中的起訖字元位置，
 * 供上下文加權分析、遮罩替換及外部加密委派定位使用。
 *
 * @param startIndex 起始字元索引（含），必須大於等於 0
 * @param endIndex   結束字元索引（不含），必須大於等於起始索引
 */
public record TextSpan(int startIndex, int endIndex) {

    /**
     * 建立文本區間並驗證索引合法性。
     *
     * @param startIndex 起始字元索引（含）
     * @param endIndex   結束字元索引（不含）
     * @throws IllegalArgumentException 當索引為負數或結束位置小於起始位置時拋出
     */
    public TextSpan {
        if (startIndex < 0 || endIndex < startIndex) {
            throw new IllegalArgumentException("Invalid TextSpan range: [" + startIndex + ", " + endIndex + ")");
        }
    }
}
