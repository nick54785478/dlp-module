package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;
import java.util.List;

/**
 * 新增或更新策略級規則覆寫命令物件（CQRS Command - Pure Data Carrier）。
 * <p>
 * 針對指定防護策略下之特定 {@link SensitivityType} 以冪等方式建立或更新三段計分權重、
 * 上下文關聯關鍵字與啟停狀態；當 {@code contextKeywords} 為空清單時，掃描期僅覆寫三段分數並沿用全域預設關鍵字。
 *
 * @param policyId             目標防護策略識別碼
 * @param sensitivityType      目標機敏資料大類
 * @param enabled              於本策略下是否啟用此大類偵測
 * @param baseScore            格式初篩基礎分數（0.0 ~ 1.0）
 * @param validationBoostScore 演算法校驗加權分數（0.0 ~ 1.0）
 * @param contextBoostScore    上下文關鍵字加權分數（0.0 ~ 1.0）
 * @param contextKeywords      策略專屬上下文關鍵字清單（空清單代表沿用全域預設）
 */
public record UpsertPolicyRuleCommand(
        PolicyId policyId,
        SensitivityType sensitivityType,
        boolean enabled,
        double baseScore,
        double validationBoostScore,
        double contextBoostScore,
        List<String> contextKeywords
) {
}
