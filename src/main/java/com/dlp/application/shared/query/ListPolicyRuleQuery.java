package com.dlp.application.shared.query;

import com.dlp.application.shared.vo.PolicyId;

/**
 * 查詢指定防護策略規則覆寫清單查詢物件（CQRS Query - Pure Data Carrier）。
 *
 * @param policyId 目標防護策略識別碼
 */
public record ListPolicyRuleQuery(
        PolicyId policyId
) {
}
