package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * API 異常錯誤回應載體（Outbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵循 {@code N + Ved + Resource} 命名規範，供全域異常處理器回傳統一結構之錯誤訊息。
 *
 * @param errorCode 錯誤代碼
 * @param message   可讀錯誤說明
 * @param timestamp 錯誤發生時間
 */
@Schema(description = "標準 API 異常錯誤回應載體")
public record ErrorOccurredResource(
        @Schema(description = "模組定義之錯誤代碼", example = "DLP_POLICY_NOT_FOUND")
        String errorCode,
        @Schema(description = "錯誤原因說明", example = "DLP policy not found: policy-unknown")
        String message,
        @Schema(description = "錯誤發生時間（UTC）")
        Instant timestamp
) {
}
