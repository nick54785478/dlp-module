package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RuleId;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.List;

/**
 * 持久化寫入策略級規則覆寫命令物件（Outbound Write Command）。
 * <p>
 * 傳遞至 {@code PolicyRuleRepositoryPort} 執行策略規則覆寫的新增或更新落盤，
 * 與查詢端 {@code PolicyRuleOverrideGottenResult} 徹底隔離。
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
public record SavePolicyRuleCommand(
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
