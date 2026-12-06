package com.dlp.application.shared.view;

import java.util.List;

/**
 * L1 正則偵測規則清單唯讀投影視圖（CQRS Read Projection / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Searched + View} 命名規範。
 *
 * @param items      規則投影視圖清單
 * @param totalCount 總筆數
 */
public record PatternRuleSearchedView(
        List<PatternRuleGottenView> items,
        int totalCount
) {
}
