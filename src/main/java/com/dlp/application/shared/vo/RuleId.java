package com.dlp.application.shared.vo;

import java.util.Objects;

/**
 * DLP 偵測規則識別碼值物件（Value Object）。
 * <p>
 * 唯一識別策略內的單一偵測規則（例如台灣身分證規則、統一編號規則、API Key 規則等）。
 *
 * @param value 規則唯一識別字串
 */
public record RuleId(String value) {

    /**
     * 建立規則識別碼並驗證其有效性。
     *
     * @param value 規則唯一識別字串
     * @throws IllegalArgumentException 當識別字串為空或僅含空白時拋出
     */
    public RuleId {
        if (Objects.isNull(value) || value.isBlank()) {
            throw new IllegalArgumentException("RuleId value must not be null or blank");
        }
    }
}
