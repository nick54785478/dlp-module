package com.dlp.application.shared.exception;

/**
 * 查無指定 L1 正則偵測規則時拋出之應用層異常。
 */
public class PatternRuleNotFoundException extends RuntimeException {

    /**
     * 建立查無正則規則異常。
     *
     * @param message 異常說明訊息
     */
    public PatternRuleNotFoundException(String message) {
        super(message);
    }
}
