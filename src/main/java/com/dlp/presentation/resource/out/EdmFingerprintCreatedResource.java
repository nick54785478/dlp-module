package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * 新增單筆 EDM 指紋回應載體（Pure Data Carrier，不含任何明文）。
 *
 * @param fingerprintId   指紋條目唯一識別碼
 * @param fingerprintHash 64 碼小寫 Salted SHA-256 指紋
 * @param datasetName     所屬名單資料集分類
 * @param externalRefId   上游來源系統同步鍵值（選填）
 * @param maskedHint      不可逆去敏顯示提示（選填）
 * @param description     管理備註
 * @param builtIn         是否為系統預載種子指紋
 * @param enabled         是否啟用
 * @param updatedAt       建立時間
 */
@Schema(description = "新增單筆 EDM 指紋回應結果（零明文）")
public record EdmFingerprintCreatedResource(
        String fingerprintId,
        String fingerprintHash,
        String datasetName,
        String externalRefId,
        String maskedHint,
        String description,
        boolean builtIn,
        boolean enabled,
        Instant updatedAt
) {
}
