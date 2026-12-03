package com.dlp.presentation.resource.in;

import com.dlp.application.shared.vo.ContentChannel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * 純文字機敏資料掃描請求載體（Inbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵循 {@code V + N + Resource} 命名規範，僅作為對外 API 請求資料載體，
 * 禁止於本類別內部撰寫任何轉換邏輯。
 *
 * @param policyId        指定套用的防護策略識別碼（省略或為 null 時採用系統預設策略）
 * @param channel         資料輸入管道（省略時預設為 {@code TEXT}）
 * @param content         待掃描之純文字內容（不可為 null）
 * @param enableL2AiCheck 是否允許啟用 L2 本地 AI 進階辨識
 * @param traceId         外部請求追蹤識別碼（供稽核紀錄關聯使用）
 */
@Schema(description = "純文字機敏資料掃描請求載體")
public record InspectTextResource(
        @Schema(description = "套用的防護策略識別碼，省略時自動採用系統預設策略", example = "policy-default-tw", nullable = true)
        String policyId,
        @Schema(description = "資料輸入管道（省略預設為 TEXT）", example = "API_PAYLOAD", nullable = true)
        ContentChannel channel,
        @Schema(description = "待掃描之原始純文字內容", example = "人員編號 A123456789 已核發通行證", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "content must not be null")
        String content,
        @Schema(description = "是否允許在必要時啟用 L2 本地 AI（NER／語意）複檢", example = "false", defaultValue = "false")
        Boolean enableL2AiCheck,
        @Schema(description = "外部請求追蹤識別碼，供去敏稽核紀錄關聯排障", example = "trace-20261203-001", nullable = true)
        String traceId
) {
}
