package com.dlp.application.shared.command;

import java.util.List;

/**
 * 批次匯入企業精準名單（EDM）指紋命令物件（CQRS Command，Pure Data Carrier）。
 * <p>
 * 適用於 CRM／HR／上游系統大量同步 VIP 名單指紋；整批寫入完成後僅觸發單次無鎖 {@code BloomFilter}
 * 熱重建，避免逐筆重建快照之效能損耗。
 *
 * @param datasetName    批次歸屬之名單資料集分類（不可空白）
 * @param items          待匯入之指紋條目清單（不可為空）
 * @param skipDuplicates 遇到已存在指紋時是否略過計數（{@code true} 冪等略過；{@code false} 拋出 409 衝突）
 * @param enabled        匯入條目之啟用狀態
 */
public record ImportEdmFingerprintCommand(
        String datasetName,
        List<ImportEdmFingerprintItem> items,
        boolean skipDuplicates,
        boolean enabled
) {

    /**
     * 單筆批次匯入項目（{@code fingerprintHash} 與 {@code rawValue} 二擇一）。
     *
     * @param fingerprintHash 預先計算之 64 碼 SHA-256 指紋
     * @param rawValue        選配原始值（須開啟 {@code allow-raw-import}，落盤前即刻雜湊）
     * @param externalRefId   上游來源系統同步鍵值（選填）
     * @param maskedHint      不可逆去敏顯示提示（選填）
     * @param description     無明文備註（選填）
     */
    public record ImportEdmFingerprintItem(
            String fingerprintHash,
            String rawValue,
            String externalRefId,
            String maskedHint,
            String description
    ) {
    }
}
