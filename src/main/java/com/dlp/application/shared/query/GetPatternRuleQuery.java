package com.dlp.application.shared.query;

import com.dlp.application.shared.vo.RuleId;

/**
 * 查詢單筆 L1 正則偵測規則 Query 物件（CQRS Query）。
 * <p>
 * 嚴格遵守 {@code V + N + Query} 命名規範。
 *
 * @param ruleId 目標規則唯一識別碼
 */
public record GetPatternRuleQuery(RuleId ruleId) {
}
