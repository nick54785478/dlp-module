package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RuleId;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.List;

/**
 * 策略級規則覆寫查詢結果資料傳輸物件（DTO - Pure Data Carrier）。
 * <p>
 * 承載指定防護策略下針對單一 {@link SensitivityType} 之細粒度三段評分、上下文關鍵字與啟停覆寫設定，
 * 不含任何轉換邏輯；視圖轉換統一交由 {@code PolicyRuleDtoAssembler} 執行。
 *
 * @param ruleId               策略覆寫規則唯一識別碼
 * @param policyId             所屬防護策略識別碼
 * @param sensitivityType      套用覆寫之機敏資料大類
 * @param enabled              於該策略下是否啟用此大類偵測（{@code false} 表示本策略單項停用）
 * @param baseScore            第一段格式初篩覆寫基礎分數（0.0 ~ 1.0）
 * @param validationBoostScore 第二段演算法校驗覆寫加權分數（0.0 ~ 1.0）
 * @param contextBoostScore    第三段上下文關鍵字覆寫加權分數（0.0 ~ 1.0）
 * @param contextKeywords      策略專屬上下文關鍵字清單（若為空清單則沿用全域正則規則預設關鍵字）
 * @param updatedAt            最後異動時間（UTC）
 */
public record PolicyRuleOverrideGottenResult(
        RuleId ruleId,
        PolicyId policyId,
        SensitivityType sensitivityType,
        boolean enabled,
        double baseScore,
        double validationBoostScore,
        double contextBoostScore,
        List<String> contextKeywords,
        Instant updatedAt
) {
}
