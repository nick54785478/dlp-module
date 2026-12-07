package com.dlp.presentation.resource.in;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新增單筆 EDM 指紋請求載體（Pure Data Carrier，嚴禁內含轉換邏輯）。
 * <p>
 * {@code fingerprintHash} 與 {@code rawValue} 須二擇一提供；正式環境建議僅提供 64 碼預先雜湊之
 * {@code fingerprintHash}（{@code rawValue} 須系統開啟 {@code dlp.edm.allow-raw-import=true} 方可使用，
 * 且入庫前即刻單向雜湊，絕不落盤明文）。
 *
 * @param fingerprintHash 來源端預先計算之 64 碼十六進位 Salted SHA-256 指紋
 * @param rawValue        選配原始值（須開啟 {@code allow-raw-import}，入庫前即刻轉雜湊）
 * @param datasetName     名單資料集分類（如 {@code VIP_CUSTOMERS}）
 * @param externalRefId   上游來源系統同步識別鍵（選填，不含明文）
 * @param maskedHint      不可逆去敏顯示提示（選填，如 {@code A12****789}）
 * @param description     不含明文之管理備註（選填）
 * @param enabled         是否立即啟用（選填，預設 {@code true}）
 */
@Schema(description = "新增單筆 EDM 企業精準名單指紋請求（零明文落盤）")
public record CreateEdmFingerprintResource(
        @Schema(description = "來源端預先加鹽計算之 64 碼十六進位 SHA-256 指紋（與 rawValue 二擇一，正式環境推薦）",
                example = "655bdb2b009ec754780e186f51e01f741896f558781cfc5eb1b654f2cc9317fd")
        @Size(max = 64, message = "fingerprintHash length must not exceed 64")
        String fingerprintHash,

        @Schema(description = "選配原始值（僅於系統開啟 dlp.edm.allow-raw-import=true 時允許，落盤前即刻單向雜湊不留明文）")
        @Size(max = 256, message = "rawValue length must not exceed 256")
        String rawValue,

        @Schema(description = "所屬名單資料集分類", example = "VIP_CUSTOMERS")
        @NotBlank(message = "datasetName must not be blank")
        @Size(max = 64, message = "datasetName length must not exceed 64")
        String datasetName,

        @Schema(description = "上游來源系統同步鍵值（選填，不含個資明文）", example = "CRM-VIP-202612-001")
        @Size(max = 128, message = "externalRefId length must not exceed 128")
        String externalRefId,

        @Schema(description = "不可逆去敏顯示提示（選填，便於後台辨識但不具還原性）", example = "VIP****001")
        @Size(max = 64, message = "maskedHint length must not exceed 64")
        String maskedHint,

        @Schema(description = "不含明文之管理與來源備註（選填）", example = "高資產客戶名單同步")
        @Size(max = 256, message = "description length must not exceed 256")
        String description,

        @Schema(description = "建立後是否立即啟用並納入線上 BloomFilter（預設 true）", example = "true")
        Boolean enabled
) {
}
