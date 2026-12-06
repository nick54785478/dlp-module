package com.dlp.presentation.resource.in;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.util.List;

/**
 * 新增或更新策略級規則覆寫請求載體（Inbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code V + N + Resource} 命名規範，不含任何轉換邏輯；
 * 當 {@code contextKeywords} 為空陣列或省略時，掃描期僅覆寫三段評分並沿用全域正則規則預設關鍵字。
 */
@Schema(description = "策略級規則覆寫請求載體（冪等新增或更新指定策略下單一機敏大類之三段分數、上下文關鍵字與啟停狀態）")
public record UpsertPolicyRuleResource(
        @Schema(description = "於本策略下是否啟用此機敏大類偵測（設為 false 表示單項停用）", example = "true", defaultValue = "true")
        Boolean enabled,

        @Schema(description = "覆寫之第一段格式初篩基礎分數（0.0 ~ 1.0）", example = "0.55")
        @DecimalMin(value = "0.0", message = "baseScore must be >= 0.0")
        @DecimalMax(value = "1.0", message = "baseScore must be <= 1.0")
        double baseScore,

        @Schema(description = "覆寫之第二段演算法校驗加權分數（0.0 ~ 1.0）", example = "0.40")
        @DecimalMin(value = "0.0", message = "validationBoostScore must be >= 0.0")
        @DecimalMax(value = "1.0", message = "validationBoostScore must be <= 1.0")
        double validationBoostScore,

        @Schema(description = "覆寫之第三段上下文視窗關鍵字加權分數（0.0 ~ 1.0）", example = "0.05")
        @DecimalMin(value = "0.0", message = "contextBoostScore must be >= 0.0")
        @DecimalMax(value = "1.0", message = "contextBoostScore must be <= 1.0")
        double contextBoostScore,

        @Schema(description = "策略專屬上下文關鍵字清單（空陣列代表僅覆寫三段分數並沿用全域預設關鍵字）", example = "[\"專案代號\", \"統一編號\"]")
        List<String> contextKeywords
) {
}
