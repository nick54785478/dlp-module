package com.dlp.application.shared.vo;

/**
 * 企業精準名單（EDM）指紋條目唯一識別碼值物件（Value Object）。
 *
 * @param value 非空白之指紋條目識別碼字串
 */
public record EdmFingerprintId(String value) {

    /**
     * 建立 EDM 指紋識別碼並驗證不可為空白。
     *
     * @param value 指紋條目識別碼
     * @throws IllegalArgumentException 當 {@code value} 為 null 或空白時拋出
     */
    public EdmFingerprintId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("EdmFingerprintId must not be null or blank");
        }
        value = value.trim();
    }
}
