package com.dlp.application.shared.vo;

/**
 * DLP 處置動作列舉值物件（Value Object）。
 * <p>
 * 代表策略評估完成後，系統對掃描標的所決定的最終防護處置行為。
 */
public enum DispositionAction {

    /** 未命中或風險低於閾值，正常放行 */
    ALLOW,

    /** 不中斷原流程，僅產生去敏稽核與告警紀錄 */
    AUDIT,

    /** 執行無金鑰不可逆遮罩或去敏替換 */
    MASK,

    /** 標記機敏區間並委派外部 KMS／加密服務進行可逆加密或代幣化 */
    DELEGATE_ENCRYPT,

    /** 直接阻斷高風險機敏資料傳輸或存取 */
    BLOCK
}
