package com.dlp.application.shared.vo;

import java.util.Objects;

/**
 * DLP 防護策略識別碼值物件（Value Object）。
 * <p>
 * 唯一識別一組 DLP 防護策略設定，不可為空或空白字串。
 *
 * @param value 策略唯一識別字串
 */
public record PolicyId(String value) {

    /**
     * 建立策略識別碼並驗證其有效性。
     *
     * @param value 策略唯一識別字串
     * @throws IllegalArgumentException 當識別字串為空或僅含空白時拋出
     */
    public PolicyId {
        if (Objects.isNull(value) || value.isBlank()) {
            throw new IllegalArgumentException("PolicyId value must not be null or blank");
        }
    }
}
