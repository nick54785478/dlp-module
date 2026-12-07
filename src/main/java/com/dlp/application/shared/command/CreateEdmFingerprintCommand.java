package com.dlp.application.shared.command;

/**
 * 新增單筆企業精準名單（EDM）指紋命令物件（CQRS Command，Pure Data Carrier）。
 * <p>
 * 支援二擇一輸入方式：
 * <ul>
 *   <li><strong>預先雜湊模式（正式推薦）</strong>：提供 {@code fingerprintHash}（64 碼十六進位 Salted SHA-256），
 *       全程零明文接觸 DLP。</li>
 *   <li><strong>即時雜湊模式（選配，須開啟 {@code dlp.edm.allow-raw-import=true}）</strong>：提供 {@code rawValue}，
 *       入庫前即刻以鹽值轉為 64 碼指紋並丟棄明文。</li>
 * </ul>
 *
 * @param fingerprintHash 來源端預先計算之 64 碼 SHA-256 指紋（與 {@code rawValue} 二擇一）
 * @param rawValue        選配原始值（僅於開啟 {@code allow-raw-import} 時允許，入庫前即刻雜湊不留明文）
 * @param datasetName     所屬名單資料集分類（如 {@code VIP_CUSTOMERS}）
 * @param externalRefId   選配上游來源系統同步鍵值（不含明文）
 * @param maskedHint      選配不可逆去敏顯示提示（如 {@code A12****789}）
 * @param description     不含明文之管理備註
 * @param enabled         建立後是否立即啟用並納入線上 {@code BloomFilter}
 */
public record CreateEdmFingerprintCommand(
        String fingerprintHash,
        String rawValue,
        String datasetName,
        String externalRefId,
        String maskedHint,
        String description,
        boolean enabled
) {
}
