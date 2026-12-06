package com.dlp.presentation.resource.in;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 更新敏感詞彙請求載體（Inbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code V + N + Resource} 命名規範，支援調整內建或自訂詞彙之分類、風險分數、說明與啟停狀態。
 */
@Schema(description = "更新 L1 敏感詞典詞彙請求載體（支援內建詞調分／停用，更新後立即熱重載）")
public record UpdateDictionaryKeywordResource(
        @Schema(description = "更新後之詞彙業務分類", example = "PROJECT_CODE")
        @NotBlank(message = "category must not be blank")
        @Size(max = 32, message = "category length must not exceed 32")
        String category,

        @Schema(description = "更新後之命中信心分數（0.0 ~ 1.0）", example = "0.85")
        @DecimalMin(value = "0.0", message = "confidenceScore must be >= 0.0")
        @DecimalMax(value = "1.0", message = "confidenceScore must be <= 1.0")
        double confidenceScore,

        @Schema(description = "更新後之詞彙用途說明（選填）", example = "調降為遮罩等級")
        @Size(max = 256, message = "description length must not exceed 256")
        String description,

        @Schema(description = "是否啟用（設為 false 立即自線上自動機快照移除）", example = "true")
        @NotNull(message = "enabled must not be null")
        Boolean enabled
) {
}
