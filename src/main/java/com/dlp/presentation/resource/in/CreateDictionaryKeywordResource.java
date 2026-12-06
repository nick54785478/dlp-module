package com.dlp.presentation.resource.in;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新增敏感詞彙請求載體（Inbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code V + N + Resource} 命名規範，不含任何轉換邏輯。
 */
@Schema(description = "新增自訂 L1 敏感詞典詞彙請求載體（寫入後立即重建 Aho-Corasick 自動機熱重載）")
public record CreateDictionaryKeywordResource(
        @Schema(description = "敏感詞彙原文（不分大小寫唯一）", example = "Project-Orion")
        @NotBlank(message = "keyword must not be blank")
        @Size(max = 128, message = "keyword length must not exceed 128")
        String keyword,

        @Schema(description = "詞彙業務分類（如 CLASSIFICATION、PROJECT_CODE、BLACKLIST）", example = "PROJECT_CODE")
        @NotBlank(message = "category must not be blank")
        @Size(max = 32, message = "category length must not exceed 32")
        String category,

        @Schema(description = "命中該詞彙時之信心分數（0.0 ~ 1.0）", example = "0.96")
        @DecimalMin(value = "0.0", message = "confidenceScore must be >= 0.0")
        @DecimalMax(value = "1.0", message = "confidenceScore must be <= 1.0")
        double confidenceScore,

        @Schema(description = "詞彙用途與維護說明（選填）", example = "2026 機密併購專案代號")
        @Size(max = 256, message = "description length must not exceed 256")
        String description,

        @Schema(description = "建立後是否立即啟用並載入線上詞典快照", example = "true", defaultValue = "true")
        Boolean enabled
) {
}
