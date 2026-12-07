package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.EdmFingerprintId;
import java.time.Instant;

/**
 * 企業精準名單（EDM）指紋更新完成結果 DTO（Write Result / Pure Data Carrier，不含明文）。
 * <p>
 * 嚴格遵守 {@code N + Ved + Result} 寫入端結果命名規範，專責回傳 {@code UpdateEdmFingerprintUseCase}
 * 更新完成後之指紋摘要，與查詢端 {@link EdmFingerprintGottenResult} 分離。
 *
 * @param fingerprintId   指紋條目唯一識別碼
 * @param fingerprintHash 64 碼小寫 Salted SHA-256 不可逆指紋
 * @param datasetName     更新後之名單資料集分類
 * @param externalRefId   更新後之上游來源系統同步鍵值（選填）
 * @param maskedHint      更新後之不可逆去敏顯示提示（選填）
 * @param description     更新後之管理備註（不含明文）
 * @param builtIn         是否為系統預載種子指紋
 * @param enabled         更新後之啟停狀態
 * @param updatedAt       最後異動時間（UTC）
 */
public record EdmFingerprintUpdatedResult(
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
