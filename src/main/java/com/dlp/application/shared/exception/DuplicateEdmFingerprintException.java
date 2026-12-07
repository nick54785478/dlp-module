package com.dlp.application.shared.exception;

/**
 * 欲新增之 EDM 64 碼 Salted SHA-256 指紋已存在時拋出之衝突例外（對應 HTTP 409）。
 */
public class DuplicateEdmFingerprintException extends RuntimeException {

    /**
     * 建立 EDM 指紋重複例外（僅記錄前 12 碼前綴以便辨識，不暴露不必要資訊）。
     *
     * @param fingerprintHash 重複之 64 碼小寫指紋
     */
    public DuplicateEdmFingerprintException(String fingerprintHash) {
        super("EDM fingerprint already exists: "
                + (fingerprintHash != null && fingerprintHash.length() >= 12
                ? fingerprintHash.substring(0, 12) + "..."
                : fingerprintHash));
    }
}
