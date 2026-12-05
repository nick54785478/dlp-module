package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.RuleId;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 單筆 L1 正則偵測規則資料載體（DTO / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Gotten + Result} 命名規範，採用開放式 {@code validatorType} 字串代碼與
 * 參數化 {@code validatorConfig} 映射，支援免改碼配置通用數學與資訊熵驗證器。
 *
 * @param ruleId               規則唯一識別碼
 * @param ruleCode             唯一業務規則代碼（如 {@code TW_NATIONAL_ID}、{@code JP_MY_NUMBER}）
 * @param region               適用區域標籤（如 {@code TW}、{@code JP}、{@code EU}、{@code GLOBAL}）
 * @param category             規則群組分類（如 {@code PII}、{@code FINANCE}、{@code CLOUD_SECRET}、{@code INFRA}）
 * @param sensitivityType      歸屬之機敏資料大類（支援一對多掛載多條規則）
 * @param regexPattern         Google RE2/J 語法正則表達式
 * @param validatorType        第二段確定性演算法驗證器開放代碼（如 {@code SHANNON_ENTROPY}、{@code WEIGHTED_MODULO}）
 * @param validatorConfig      驗證器動態參數設定（如 {@code {"minEntropy": 3.3}} 或權重／模數／CIDR 清單）
 * @param baseScore            第一段格式初篩基礎分數（0.0 ~ 1.0）
 * @param validationBoostScore 第二段演算法校驗通過加分（0.0 ~ 1.0）
 * @param contextBoostScore    第三段上下文視窗關鍵字加分（0.0 ~ 1.0）
 * @param contextKeywords      預設上下文關聯關鍵字清單
 * @param builtIn              是否為系統預載內建規則
 * @param enabled              是否啟用此規則
 * @param updatedAt            最後異動時間戳記（UTC）
 */
public record PatternRuleGottenResult(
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
