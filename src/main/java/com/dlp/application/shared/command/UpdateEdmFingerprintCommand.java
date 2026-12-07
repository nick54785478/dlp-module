package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.EdmFingerprintId;

/**
 * 更新既有 EDM 指紋中繼資料與啟停狀態命令物件（CQRS Command，Pure Data Carrier）。
 *
 * @param fingerprintId 目標指紋條目識別碼
 * @param datasetName   更新後名單資料集分類
 * @param externalRefId 更新後上游來源系統同步鍵值（選填）
 * @param maskedHint    更新後不可逆去敏顯示提示（選填）
 * @param description   更新後管理備註（選填）
 * @param enabled       更新後啟停狀態（改為 {@code false} 即自線上 {@code BloomFilter} 移除）
 */
public record UpdateEdmFingerprintCommand(
        EdmFingerprintId fingerprintId,
        String datasetName,
        String externalRefId,
        String maskedHint,
        String description,
        boolean enabled
) {
}
