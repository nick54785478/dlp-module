package com.dlp.presentation.resource.out;

import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.SensitivityType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

/**
 * 去敏稽核多維度統計摘要回應載體（Outbound Resource / Pure Data Carrier）。
 */
@Schema(description = "去敏掃描稽核多維度統計摘要回應載體")
public record AuditStatisticsRetrievedResource(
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
