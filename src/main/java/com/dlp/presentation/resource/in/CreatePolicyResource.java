package com.dlp.presentation.resource.in;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.SensitivityType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Set;

/**
 * 建立 DLP 防護策略請求載體（Inbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵循 {@code V + N + Resource} 命名規範，僅承載請求參數與基本格式驗證，
 * 轉換為應用層命令之職責交由 {@code PolicyResourceAssembler} 執行。
 *
 * @param name           策略名稱（不可空白）
 * @param description    策略說明
 * @param enabled        建立後是否立即啟用
 * @param enabledTypes   啟用偵測的機敏資料分類集合
 * @param auditThreshold 觸發告警最低門檻（0.0 ~ 1.0）
 * @param maskThreshold  觸發遮罩／加密最低門檻（0.0 ~ 1.0）
 * @param blockThreshold 觸發阻斷最低門檻（0.0 ~ 1.0）
 * @param defaultAction  預設處置動作
 * @param maskingMode    無金鑰不可逆遮罩模式
 */
@Schema(description = "建立 DLP 防護策略請求載體")
public record CreatePolicyResource(
        @Schema(description = "策略名稱（全系統唯一）", example = "strict-ai-prompt-dlp", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "name must not be blank")
        String name,
        @Schema(description = "策略用途與適用場景說明", example = "AI 對話視窗嚴格個資防護策略")
        String description,
        @Schema(description = "建立後是否立即啟用", example = "true")
        boolean enabled,
        @Schema(description = "啟用偵測的機敏資料分類集合", example = "[\"TW_NATIONAL_ID\", \"TW_UNIFIED_BUSINESS_NO\", \"API_KEY\"]", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "enabledTypes must not be null")
        Set<SensitivityType> enabledTypes,
        @Schema(description = "觸發稽核告警（AUDIT）最低信心分數門檻（須滿足 audit <= mask <= block）", example = "0.4")
        @DecimalMin("0.0") @DecimalMax("1.0")
        double auditThreshold,
        @Schema(description = "觸發遮罩或委派加密（MASK / DELEGATE_ENCRYPT）最低信心分數門檻", example = "0.7")
        @DecimalMin("0.0") @DecimalMax("1.0")
        double maskThreshold,
        @Schema(description = "觸發阻斷（BLOCK）最低信心分數門檻", example = "0.9")
        @DecimalMin("0.0") @DecimalMax("1.0")
        double blockThreshold,
        @Schema(description = "達遮罩門檻時之預設處置動作", example = "MASK", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "defaultAction must not be null")
        DispositionAction defaultAction,
        @Schema(description = "無金鑰不可逆遮罩模式", example = "PARTIAL_MASK", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "maskingMode must not be null")
        MaskingMode maskingMode
) {
}
