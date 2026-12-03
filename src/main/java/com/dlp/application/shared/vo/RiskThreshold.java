package com.dlp.application.shared.vo;

/**
 * 風險處置閾值設定值物件（Value Object）。
 * <p>
 * 定義從低至高三個風險處置門檻：{@code auditThreshold <= maskThreshold <= blockThreshold}，
 * 讓策略引擎可依據三段式驗證聚合後的信心分數決定對應處置動作。
 *
 * @param auditThreshold 觸發稽核告警（AUDIT）的最低信心分數（0.0 ~ 1.0）
 * @param maskThreshold  觸發遮罩或委派加密（MASK / DELEGATE_ENCRYPT）的最低信心分數（0.0 ~ 1.0）
 * @param blockThreshold 觸發阻斷（BLOCK）的最低信心分數（0.0 ~ 1.0）
 */
public record RiskThreshold(
        double auditThreshold,
        double maskThreshold,
        double blockThreshold
) {

    /**
     * 建立風險處置閾值並驗證各門檻皆介於 [0.0, 1.0] 且呈遞增關係。
     *
     * @param auditThreshold 告警閾值
     * @param maskThreshold  遮罩／加密閾值
     * @param blockThreshold 阻斷閾值
     * @throws IllegalArgumentException 當數值超出範圍或未滿足遞增順序時拋出
     */
    public RiskThreshold {
        if (!isValidScore(auditThreshold) || !isValidScore(maskThreshold) || !isValidScore(blockThreshold)) {
            throw new IllegalArgumentException("All thresholds must be between 0.0 and 1.0");
        }
        if (auditThreshold > maskThreshold || maskThreshold > blockThreshold) {
            throw new IllegalArgumentException(
                    "Thresholds must satisfy auditThreshold <= maskThreshold <= blockThreshold");
        }
    }

    private static boolean isValidScore(double score) {
        return !Double.isNaN(score) && score >= 0.0 && score <= 1.0;
    }
}
