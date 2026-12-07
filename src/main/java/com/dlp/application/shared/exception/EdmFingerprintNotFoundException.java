package com.dlp.application.shared.exception;

/**
 * 查無指定企業精準名單（EDM）指紋條目時拋出之應用層例外（對應 HTTP 404）。
 */
public class EdmFingerprintNotFoundException extends RuntimeException {

    /**
     * 建立查無 EDM 指紋例外。
     *
     * @param message 錯誤描述
     */
    public EdmFingerprintNotFoundException(String message) {
        super(message);
    }
}
