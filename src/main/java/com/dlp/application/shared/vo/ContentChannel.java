package com.dlp.application.shared.vo;

/**
 * 資料輸入管道列舉值物件（Value Object）。
 * <p>
 * 標示待掃描資料的來源管道，協助策略引擎依據不同業務情境套用差異化防護門檻。
 */
public enum ContentChannel {

    /** 一般純文字輸入 */
    TEXT,

    /** 檔案／文件內容（如 PDF、Office、壓縮檔） */
    DOCUMENT,

    /** API 請求或回應酬載 */
    API_PAYLOAD,

    /** 送往或來自 AI／LLM 互動之文本內容 */
    AI_PROMPT
}
