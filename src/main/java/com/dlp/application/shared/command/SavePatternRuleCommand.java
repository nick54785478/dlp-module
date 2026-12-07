package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.RuleId;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 持久化寫入 L1 正則偵測規則命令物件（Outbound Write Command）。
 * <p>
 * 傳遞至 {@code PatternRuleRepositoryPort} 執行正則規則的新增或更新落盤，
 * 與查詢端 {@code PatternRuleGottenResult} 徹底隔離。
 *
 * @param ruleId               規則唯一識別碼
 * @param ruleCode             唯一業務規則代碼（大寫）
 * @param region               適用區域標籤（大寫）
 * @param category             規則群組分類（大寫）
 * @param sensitivityType      歸屬之機敏資料大類
 * @param regexPattern         Google RE2/J 語法正則表達式
 * @param validatorType        第二段驗證器代碼（大寫）
 * @param validatorConfig      驗證器動態參數設定
 * @param baseScore            第一段格式初篩基礎分數（0.0 ~ 1.0）
 * @param validationBoostScore 第二段演算法校驗通過加分（0.0 ~ 1.0）
 * @param contextBoostScore    第三段上下文視窗關鍵字加分（0.0 ~ 1.0）
 * @param contextKeywords      預設上下文關聯關鍵字清單
 * @param builtIn              是否為系統預載內建規則
 * @param enabled              是否啟用此規則
 * @param updatedAt            最後異動時間戳記（UTC）
 */
public record SavePatternRuleCommand(
        RuleId ruleId,
        String ruleCode,
        String region,
        String category,
        SensitivityType sensitivityType,
        String regexPattern,
        String validatorType,
        Map<String, Object> validatorConfig,
        double baseScore,
        double validationBoostScore,
        double contextBoostScore,
        List<String> contextKeywords,
        boolean builtIn,
        boolean enabled,
        Instant updatedAt
) {
}
