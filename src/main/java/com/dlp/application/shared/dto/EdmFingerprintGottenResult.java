package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.EdmFingerprintId;
import java.time.Instant;

/**
 * 單筆企業精準名單（EDM）指紋結果 DTO（Pure Data Carrier，不含原始明文）。
 *
 * @param fingerprintId   指紋條目唯一識別碼
 * @param fingerprintHash 64 碼小寫 Salted SHA-256 不可逆指紋
 * @param datasetName     所屬名單資料集分類
 * @param externalRefId   上游來源系統同步鍵值（選填）
 * @param maskedHint      不可逆去敏顯示提示（選填，如 {@code A12****789}）
 * @param description     不含明文之管理備註
 * @param builtIn         是否為系統預載種子指紋
 * @param enabled         是否啟用
 * @param updatedAt       最後異動時間
 */
public record EdmFingerprintGottenResult(
        EdmFingerprintId fingerprintId,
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
