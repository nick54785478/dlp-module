package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 策略級規則覆寫清單查詢回應載體（Outbound Resource / Pure Data Carrier）。
 */
@Schema(description = "指定防護策略下所有規則覆寫明細之清單回應載體")
public record PolicyRuleListedResource(
        String policyId,
        List<PolicyRuleRetrievedResource> items,
        int totalCount
) {
}
