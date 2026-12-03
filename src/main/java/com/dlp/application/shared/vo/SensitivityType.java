package com.dlp.application.shared.vo;

/**
 * 機敏資料分類列舉值物件（Value Object）。
 * <p>
 * 定義本 DLP 模組支援辨識的台灣在地化個資、企業資訊、金融資訊、開發憑證、
 * 企業自訂機密以及非結構化語意類別。
 */
public enum SensitivityType {

    /** 台灣國民身分證字號 */
    TW_NATIONAL_ID,

    /** 台灣新舊式居留證號 */
    TW_RESIDENT_CERTIFICATE,

    /** 台灣公司統一編號（8 碼） */
    TW_UNIFIED_BUSINESS_NO,

    /** 台灣手機號碼 */
    TW_MOBILE_PHONE,

    /** 台灣市話號碼 */
    TW_LANDLINE_PHONE,

    /** 信用卡號 */
    CREDIT_CARD,

    /** 銀行帳號 */
    BANK_ACCOUNT,

    /** 電子郵件地址 */
    EMAIL,

    /** 內部 IP 網段位址 */
    INTERNAL_IP,

    /** 雲端或第三方服務 API Key */
    API_KEY,

    /** JWT 憑證權杖 */
    JWT_TOKEN,

    /** PEM 格式私鑰 */
    PRIVATE_KEY,

    /** 資料庫或服務連線字串 */
    CONNECTION_STRING,

    /** 企業自訂敏感關鍵字／專案代號 */
    CUSTOM_KEYWORD,

    /** 企業精準機密名單（EDM）命中 */
    EXACT_DATA_MATCH,

    /** 非結構化自然人姓名（NER） */
    PERSON_NAME,

    /** 非結構化實體地址（NER） */
    ADDRESS,

    /** 非結構化機構或公司名稱（NER） */
    ORGANIZATION,

    /** 語意層級商業機密／合約／原始碼外洩 */
    SEMANTIC_CONFIDENTIAL
}
