package com.dlp.presentation.resource.out;

import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.SensitivityType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * 單筆去敏掃描稽核紀錄回應載體（Outbound Resource / Pure Data Carrier）。
 * <p>
 * 清單檢索時 {@code findings} 為空陣列；單筆詳情查詢（{@code GET /api/v1/dlp/audits/{inspectionId}}）
 * 則附帶完整去敏命中明細清單。
 */
@Schema(description = "單筆去敏掃描稽核紀錄回應載體（零明文）")
public record AuditRetrievedResource(
        String inspectionId,
        String traceId,
        String policyId,
        ContentChannel channel,
        String detectedMimeType,
        DispositionAction action,
        double highestScore,
        int findingCount,
        List<SensitivityType> detectedTypes,
        Instant inspectedAt,
        List<AuditFindingRetrievedResource> findings
) {
}
