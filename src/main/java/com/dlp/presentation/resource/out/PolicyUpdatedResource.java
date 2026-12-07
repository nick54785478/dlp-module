package com.dlp.presentation.resource.out;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.SensitivityType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Set;

/**
 * DLP 防護策略更新完成回應載體（Outbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵循 {@code N + Ved + Resource} 命名規範，不含任何轉換邏輯。
 *
 * @param policyId       策略唯一識別碼
 * @param name           策略名稱
 * @param description    策略說明
 * @param enabled        是否啟用
 * @param enabledTypes   啟用偵測的機敏資料分類集合
 * @param auditThreshold 告警門檻
 * @param maskThreshold  遮罩／加密門檻
 * @param blockThreshold 阻斷門檻
 * @param defaultAction  預設處置動作
 * @param maskingMode    遮罩模式
 * @param updatedAt      最後更新時間
 */
@Schema(description = "更新完成之 DLP 防護策略回應載體")
public record PolicyUpdatedResource(
        @Schema(description = "策略唯一識別碼", example = "policy-12345678-abcd-4ef0-9123-456789abcdef")
        String policyId,
        @Schema(description = "更新後策略名稱", example = "strict-ai-prompt-dlp-v2")
        String name,
        @Schema(description = "更新後策略說明", example = "調整門檻並新增信用卡與私鑰偵測")
        String description,
        @Schema(description = "是否啟用", example = "true")
        boolean enabled,
        @Schema(description = "啟用偵測的機敏資料分類集合")
        Set<SensitivityType> enabledTypes,
        @Schema(description = "告警最低門檻", example = "0.35")
        double auditThreshold,
        @Schema(description = "遮罩／加密最低門檻", example = "0.65")
        double maskThreshold,
        @Schema(description = "阻斷最低門檻", example = "0.85")
        double blockThreshold,
        @Schema(description = "預設處置動作", example = "MASK")
        DispositionAction defaultAction,
        @Schema(description = "不可逆遮罩模式", example = "FULL_REDACT")
        MaskingMode maskingMode,
        @Schema(description = "最後更新時間（UTC）")
        Instant updatedAt
) {
}
