package com.dlp.presentation.resource.out;

import com.dlp.application.shared.vo.SensitivityType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * 單筆策略級規則覆寫查詢回應載體（Outbound Resource / Pure Data Carrier）。
 */
@Schema(description = "單筆策略級規則覆寫明細回應載體")
public record PolicyRuleRetrievedResource(
        String ruleId,
        String policyId,
        SensitivityType sensitivityType,
        boolean enabled,
        double baseScore,
        double validationBoostScore,
        double contextBoostScore,
        List<String> contextKeywords,
        Instant updatedAt
) {
}
