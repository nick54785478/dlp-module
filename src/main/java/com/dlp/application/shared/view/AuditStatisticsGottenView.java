package com.dlp.application.shared.view;

import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.SensitivityType;
import java.util.Map;

/**
 * 去敏稽核統計摘要唯讀投影視圖（Projection View - Pure Data Carrier）。
 *
 * @param totalAuditCount        符合條件之稽核事件總筆數
 * @param totalFindingCount      對應稽核事件之命中明細總筆數
 * @param blockedCount           觸發 {@code BLOCK} 之事件數
 * @param maskedCount            觸發 {@code MASK} 之事件數
 * @param auditedCount           觸發 {@code AUDIT} 之事件數
 * @param delegatedEncryptCount  觸發 {@code DELEGATE_ENCRYPT} 之事件數
 * @param countByAction          依處置動作分組之事件計數
 * @param countByChannel         依資料輸入管道分組之事件計數
 * @param countBySensitivityType 依機敏資料分類分組之命中明細計數
 * @param countByDetector        依偵測器名稱分組之命中明細計數
 */
public record AuditStatisticsGottenView(
        long totalAuditCount,
        long totalFindingCount,
        long blockedCount,
        long maskedCount,
        long auditedCount,
        long delegatedEncryptCount,
        Map<DispositionAction, Long> countByAction,
        Map<ContentChannel, Long> countByChannel,
        Map<SensitivityType, Long> countBySensitivityType,
        Map<String, Long> countByDetector
) {
}
