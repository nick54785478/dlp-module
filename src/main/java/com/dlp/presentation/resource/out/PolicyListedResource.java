package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * DLP 防護策略清單檢索回應載體（Outbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵循 {@code N + Ved + Resource} 命名規範，不含任何轉換邏輯。
 *
 * @param items      符合條件之防護策略回應清單
 * @param totalCount 符合條件之總筆數
 */
@Schema(description = "DLP 防護策略檢索清單回應載體")
public record PolicyListedResource(
        @Schema(description = "符合條件之防護策略清單")
        List<PolicyRetrievedResource> items,
        @Schema(description = "符合條件之策略總筆數", example = "1")
        int totalCount
) {
}
