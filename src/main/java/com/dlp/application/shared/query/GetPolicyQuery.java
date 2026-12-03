package com.dlp.application.shared.query;

import com.dlp.application.shared.vo.PolicyId;

/**
 * 查詢單一 DLP 防護策略查詢物件（Query）。
 * <p>
 * 傳遞至 {@code GetPolicyUseCase} 取得指定策略的讀取視圖。
 *
 * @param policyId 欲查詢之防護策略識別碼
 */
public record GetPolicyQuery(PolicyId policyId) {
}
