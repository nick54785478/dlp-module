package com.dlp.application.shared.view;

import java.util.List;

/**
 * 防護策略清單檢索投影視圖（Projection / Pure Data Carrier）。
 * <p>
 * 作為 {@code ListPolicyUseCase} 回傳的檢索投影集合載體。
 *
 * @param items      策略投影視圖清單
 * @param totalCount 符合查詢條件之總筆數
 */
public record PolicySearchedView(
        List<PolicyGottenView> items,
        int totalCount
) {
}
