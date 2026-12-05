package com.dlp.presentation.resource.in;

import com.dlp.application.shared.vo.SensitivityType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/**
 * 更新既有 L1 正則偵測規則請求載體（Inbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code V + N + Resource} 命名規範，不含任何轉換邏輯。
 */
@Schema(description = "更新既有 L1 正則偵測規則請求載體")
public record UpdatePatternRuleResource(
        @Schema(description = "適用區域標籤（TW / US / JP / EU / GLOBAL）", example = "GLOBAL")
        @NotBlank(message = "region must not be blank")
        @Size(max = 16, message = "region length must not exceed 16")
        String region,

        @Schema(description = "規則群組分類（PII / FINANCE / CLOUD_SECRET / INFRA）", example = "CLOUD_SECRET")
        @NotBlank(message = "category must not be blank")
        @Size(max = 32, message = "category length must not exceed 32")
        String category,

        @Schema(description = "歸屬之機敏資料大類", example = "API_KEY")
        @NotNull(message = "sensitivityType must not be null")
        SensitivityType sensitivityType,

        @Schema(description = "Google RE2/J 語法正則表達式", example = "sk_live_[0-9a-zA-Z]{24,}")
        @NotBlank(message = "regexPattern must not be blank")
        @Size(max = 1000, message = "regexPattern length must not exceed 1000")
        String regexPattern,

        @Schema(description = "開放式第二段驗證器代碼", example = "SHANNON_ENTROPY")
        @NotBlank(message = "validatorType must not be blank")
        @Size(max = 64, message = "validatorType length must not exceed 64")
        String validatorType,

        @Schema(description = "驗證器動態參數設定（JSON 物件）", nullable = true)
        Map<String, Object> validatorConfig,

        @Schema(description = "第一段格式初篩基礎分數（0.0 ~ 1.0）", example = "0.55")
        @DecimalMin(value = "0.0", message = "baseScore must be >= 0.0")
        @DecimalMax(value = "1.0", message = "baseScore must be <= 1.0")
        double baseScore,

        @Schema(description = "第二段演算法校驗加分（0.0 ~ 1.0）", example = "0.35")
        @DecimalMin(value = "0.0", message = "validationBoostScore must be >= 0.0")
        @DecimalMax(value = "1.0", message = "validationBoostScore must be <= 1.0")
        double validationBoostScore,

        @Schema(description = "第三段上下文視窗關鍵字加分（0.0 ~ 1.0）", example = "0.10")
        @DecimalMin(value = "0.0", message = "contextBoostScore must be >= 0.0")
        @DecimalMax(value = "1.0", message = "contextBoostScore must be <= 1.0")
        double contextBoostScore,

        @Schema(description = "預設上下文關聯關鍵字清單", example = "[\"stripe\", \"secret\", \"api\", \"key\"]")
        List<String> contextKeywords,

        @Schema(description = "是否啟用此規則（改為 false 立即從線上快照移除）", example = "true")
        @NotNull(message = "enabled must not be null")
        Boolean enabled
) {
}
