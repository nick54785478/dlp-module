package com.dlp.application.shared.exception;

/**
 * 查無指定掃描稽核紀錄時拋出之應用層業務例外。
 * <p>
 * 表現層全域例外處理器將其對應為 HTTP 404（{@code DLP_AUDIT_NOT_FOUND}）。
 */
public class AuditNotFoundException extends RuntimeException {

    /**
     * 建立查無掃描稽核紀錄例外。
     *
     * @param message 描述遺失檢查識別碼之錯誤訊息
     */
    public AuditNotFoundException(String message) {
        super(message);
    }
}
