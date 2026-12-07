package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * 更新 EDM 指紋中繼資料與啟停狀態回應載體（Pure Data Carrier）。
 *
 * @param fingerprintId   指紋條目唯一識別碼
 * @param fingerprintHash 64 碼小寫 Salted SHA-256 指紋
 * @param datasetName     名單資料集分類
 * @param externalRefId   上游來源系統同步鍵值
 * @param maskedHint      不可逆去敏顯示提示
 * @param description     管理備註
 * @param builtIn         是否為系統預載種子指紋
 * @param enabled         是否啟用
 * @param updatedAt       最後異動時間
 */
@Schema(description = "更新 EDM 指紋回應結果")
public record EdmFingerprintUpdatedResource(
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
