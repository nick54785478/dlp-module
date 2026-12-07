package com.dlp.presentation.resource.in;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 更新既有 EDM 指紋中繼資料與啟停狀態請求載體（Pure Data Carrier，嚴禁內含轉換邏輯）。
 *
 * @param datasetName   更新後名單資料集分類
 * @param externalRefId 更新後上游來源系統同步鍵值（選填）
 * @param maskedHint    更新後不可逆去敏顯示提示（選填）
 * @param description   更新後管理備註（選填）
 * @param enabled       更新後啟停狀態
 */
@Schema(description = "更新 EDM 指紋中繼資料與啟停狀態請求")
public record UpdateEdmFingerprintResource(
        @Schema(description = "更新後名單資料集分類", example = "VIP_CUSTOMERS")
        @NotBlank(message = "datasetName must not be blank")
        @Size(max = 64, message = "datasetName length must not exceed 64")
        String datasetName,

        @Schema(description = "更新後上游來源系統同步鍵值（選填）", example = "CRM-VIP-202612-001")
        @Size(max = 128, message = "externalRefId length must not exceed 128")
        String externalRefId,

        @Schema(description = "更新後不可逆去敏顯示提示（選填）", example = "VIP****001")
        @Size(max = 64, message = "maskedHint length must not exceed 64")
        String maskedHint,

        @Schema(description = "更新後無明文備註（選填）", example = "停用已離職人員指紋")
        @Size(max = 256, message = "description length must not exceed 256")
        String description,

        @Schema(description = "是否啟用並納入線上 BloomFilter 快照", example = "false")
        @NotNull(message = "enabled must not be null")
        Boolean enabled
) {
}
