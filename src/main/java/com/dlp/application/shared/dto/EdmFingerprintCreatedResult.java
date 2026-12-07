package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.EdmFingerprintId;
import java.time.Instant;

/**
 * 企業精準名單（EDM）指紋建立完成結果 DTO（Write Result / Pure Data Carrier，不含明文）。
 * <p>
 * 嚴格遵守 {@code N + Ved + Result} 寫入端結果命名規範，專責回傳 {@code CreateEdmFingerprintUseCase}
 * 建立完成後之指紋摘要，與查詢端 {@link EdmFingerprintGottenResult} 分離。
 *
 * @param fingerprintId   指紋條目唯一識別碼
 * @param fingerprintHash 64 碼小寫 Salted SHA-256 不可逆指紋
 * @param datasetName     所屬名單資料集分類
 * @param externalRefId   上游來源系統同步鍵值（選填）
 * @param maskedHint      不可逆去敏顯示提示（選填，如 {@code A12****789}）
 * @param description     不含明文之管理備註
 * @param builtIn         是否為系統預載種子指紋
 * @param enabled         是否啟用
 * @param updatedAt       建立完成時間（UTC）
 */
public record EdmFingerprintCreatedResult(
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
