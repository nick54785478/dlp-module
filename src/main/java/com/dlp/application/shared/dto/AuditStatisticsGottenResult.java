package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.SensitivityType;
import java.util.Map;

/**
 * 去敏稽核統計摘要結果資料傳輸物件（DTO - Pure Data Carrier）。
 * <p>
 * 彙整符合篩選條件之非放行事件總數、命中總筆數、各處置動作統計、各輸入管道統計、
 * 各機敏分類命中次數與各偵測器來源命中次數，供資安治理儀表板與合規報表使用。
 *
 * @param totalAuditCount       符合條件之稽核事件總筆數
 * @param totalFindingCount     對應稽核事件之命中明細總筆數
 * @param blockedCount          觸發 {@code BLOCK} 處置之事件數
 * @param maskedCount           觸發 {@code MASK} 處置之事件數
 * @param auditedCount          觸發 {@code AUDIT} 處置之事件數
 * @param delegatedEncryptCount 觸發 {@code DELEGATE_ENCRYPT} 處置之事件數
 * @param countByAction         依最終處置動作分組之事件計數
 * @param countByChannel        依資料輸入管道分組之事件計數
 * @param countBySensitivityType 依機敏資料大類分組之命中明細計數
 * @param countByDetector       依偵測器名稱（如 {@code pattern-re2j}、{@code dictionary-aho-corasick}、{@code edm-bloom-filter}）分組之命中明細計數
 */
public record AuditStatisticsGottenResult(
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
