package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RuleId;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.List;

/**
 * 策略級規則覆寫儲存完成結果 DTO（Write Result / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Ved + Result} 寫入端結果命名規範，專責回傳 {@code UpsertPolicyRuleUseCase}
 * 新增或更新完成後之規則覆寫摘要，與查詢端 {@link PolicyRuleOverrideGottenResult} 分離。
 *
 * @param ruleId               策略覆寫規則唯一識別碼
 * @param policyId             所屬防護策略識別碼
 * @param sensitivityType      套用覆寫之機敏資料大類
 * @param enabled              於該策略下是否啟用此大類偵測
 * @param baseScore            第一段格式初篩覆寫基礎分數（0.0 ~ 1.0）
 * @param validationBoostScore 第二段演算法校驗覆寫加權分數（0.0 ~ 1.0）
 * @param contextBoostScore    第三段上下文關鍵字覆寫加權分數（0.0 ~ 1.0）
 * @param contextKeywords      策略專屬上下文關鍵字清單
 * @param updatedAt            最後異動時間（UTC）
 */
public record PolicyRuleUpsertedResult(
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
