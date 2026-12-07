package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 系統已註冊驗證器清單回應載體（Outbound Resource / Pure Data Carrier）。
 *
 * @param items      所有已註冊之驗證器清單（含系統內建參數化驗證器與宿主外掛）
 * @param totalCount 總筆數
 */
@Schema(description = "系統已註冊 L1 開放式驗證器清單回應載體")
public record PatternValidatorListedResource(
        List<PatternValidatorRetrievedResource> items,
        int totalCount
) {
}
