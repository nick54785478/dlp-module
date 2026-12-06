package com.dlp.application.shared.view;

import java.util.List;

/**
 * 指定防護策略之規則覆寫清單唯讀投影視圖（Projection View - Pure Data Carrier）。
 *
 * @param policyId   所屬防護策略識別碼
 * @param items      該策略下所有規則覆寫唯讀視圖清單
 * @param totalCount 覆寫規則總筆數
 */
public record PolicyRuleOverrideSearchedView(
        String policyId,
        List<PolicyRuleOverrideGottenView> items,
        int totalCount
) {
}
