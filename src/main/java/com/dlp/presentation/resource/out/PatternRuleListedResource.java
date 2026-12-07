package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 正則偵測規則清單檢索回應載體（Outbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Ved + Resource} 命名規範，不含任何轉換邏輯。
 *
 * @param items      符合條件之正則規則清單
 * @param totalCount 總筆數
 */
@Schema(description = "L1 正則偵測規則清單檢索回應載體")
public record PatternRuleListedResource(
        List<PatternRuleRetrievedResource> items,
        int totalCount
) {
}
