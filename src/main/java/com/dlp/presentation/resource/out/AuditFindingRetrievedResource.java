package com.dlp.presentation.resource.out;

import com.dlp.application.shared.vo.SensitivityType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * 單筆去敏稽核命中明細回應載體（Outbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴守零明文查詢原則，僅回傳已不可逆遮罩之 {@code maskedSnippet} 與定位座標。
 */
@Schema(description = "單筆去敏稽核命中明細回應載體（零明文證據）")
public record AuditFindingRetrievedResource(
        String findingId,
        SensitivityType sensitivityType,
        int startIndex,
        int endIndex,
        double confidenceScore,
        String detectorName,
        String maskedSnippet,
        Instant createdAt
) {
}
