package com.dlp.presentation.resource.in;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 批次匯入 EDM 指紋請求載體（Pure Data Carrier，嚴禁內含轉換邏輯）。
 *
 * @param datasetName    本批次歸屬之名單資料集分類
 * @param items          待匯入之指紋條目清單（每筆 {@code fingerprintHash} 與 {@code rawValue} 二擇一）
 * @param skipDuplicates 遇到已存在指紋時是否冪等略過（選填，預設 {@code true}）
 * @param enabled        匯入條目是否立即啟用（選填，預設 {@code true}）
 */
@Schema(description = "批次匯入 EDM 指紋請求（整批完成後觸發單次無鎖熱重載）")
public record ImportEdmFingerprintResource(
        @Schema(description = "本批次歸屬之名單資料集分類", example = "VIP_CUSTOMERS")
        @NotBlank(message = "datasetName must not be blank")
        @Size(max = 64, message = "datasetName length must not exceed 64")
        String datasetName,

        @Schema(description = "待匯入之指紋條目清單（單批上限 5000 筆）")
        @NotEmpty(message = "items must not be empty")
        @Valid
        List<ImportEdmFingerprintItemResource> items,

        @Schema(description = "遇到已存在指紋時是否略過（true 冪等略過；false 回傳 409 衝突，預設 true）", example = "true")
        Boolean skipDuplicates,

        @Schema(description = "匯入條目是否立即啟用（預設 true）", example = "true")
        Boolean enabled
) {

    /**
     * 單筆批次匯入指紋條目載體。
     *
     * @param fingerprintHash 64 碼預先雜湊指紋
     * @param rawValue        選配原始值（須開啟 {@code allow-raw-import}）
     * @param externalRefId   上游來源系統同步鍵值（選填）
     * @param maskedHint      不可逆去敏顯示提示（選填）
     * @param description     不含明文之備註（選填）
     */
    @Schema(description = "單筆批次匯入 EDM 指紋項目（fingerprintHash 與 rawValue 二擇一）")
    public record ImportEdmFingerprintItemResource(
            @Schema(description = "64 碼十六進位 Salted SHA-256 指紋")
            @Size(max = 64, message = "fingerprintHash length must not exceed 64")
            String fingerprintHash,

            @Schema(description = "選配原始值（須系統開啟 allow-raw-import=true）")
            @Size(max = 256, message = "rawValue length must not exceed 256")
            String rawValue,

            @Schema(description = "上游來源系統同步鍵值（選填）", example = "CRM-BATCH-001")
            @Size(max = 128, message = "externalRefId length must not exceed 128")
            String externalRefId,

            @Schema(description = "不可逆去敏顯示提示（選填）", example = "VIP****001")
            @Size(max = 64, message = "maskedHint length must not exceed 64")
            String maskedHint,

            @Schema(description = "不含明文之備註（選填）", example = "2026Q4 VIP 名單")
            @Size(max = 256, message = "description length must not exceed 256")
            String description
    ) {
    }
}
