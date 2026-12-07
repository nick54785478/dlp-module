package com.dlp.presentation.resource.out;

import com.dlp.application.shared.vo.SensitivityType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * 策略級規則覆寫儲存完成回應載體（Outbound Resource / Pure Data Carrier）。
 */
@Schema(description = "策略級規則覆寫儲存完成回應載體")
public record PolicyRuleUpsertedResource(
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
