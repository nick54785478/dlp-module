package com.dlp.presentation.resource.out;

import com.dlp.application.shared.vo.SensitivityType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 單筆正則偵測規則查詢結果回應載體（Outbound Resource / Pure Data Carrier）。
 */
@Schema(description = "單筆 L1 正則偵測規則查詢結果回應載體")
public record PatternRuleRetrievedResource(
        String ruleId,
        String ruleCode,
        String region,
        String category,
        SensitivityType sensitivityType,
        String regexPattern,
        String validatorType,
        Map<String, Object> validatorConfig,
        double baseScore,
        double validationBoostScore,
        double contextBoostScore,
        List<String> contextKeywords,
        boolean builtIn,
        boolean enabled,
        Instant updatedAt
) {
}
