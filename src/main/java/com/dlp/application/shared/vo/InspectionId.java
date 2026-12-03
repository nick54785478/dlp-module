package com.dlp.application.shared.vo;

import java.util.Objects;

/**
 * DLP 掃描檢查識別碼值物件（Value Object）。
 * <p>
 * 用於在模組內唯一識別單次機敏資料掃描任務，不可為空或空白字串。
 *
 * @param value 檢查唯一識別字串
 */
public record InspectionId(String value) {

    /**
     * 建立檢查識別碼並驗證其有效性。
     *
     * @param value 檢查唯一識別字串
     * @throws IllegalArgumentException 當識別字串為空或僅含空白時拋出
     */
    public InspectionId {
        if (Objects.isNull(value) || value.isBlank()) {
            throw new IllegalArgumentException("InspectionId value must not be null or blank");
        }
    }
}
