package com.dlp.application.port.out;

import com.dlp.application.shared.command.RecordAuditCommand;

/**
 * 去敏稽核紀錄輸出出站埠（Outbound Port）。
 * <p>
 * 負責將 DLP 檢查結果摘要與已遮罩證據片段輸出至本地稽核日誌、資料庫或外部 SIEM 系統。
 * 實作本埠之適配器必須確保不落地任何未去敏之原始機敏明文。
 */
public interface AuditRecorderPort {

    /**
     * 寫入一筆已去敏的 DLP 稽核事件紀錄。
     *
     * @param command 去敏稽核紀錄命令物件
     */
    void record(RecordAuditCommand command);
}
