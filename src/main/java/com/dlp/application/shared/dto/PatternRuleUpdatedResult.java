package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.RuleId;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * L1 正則偵測規則更新完成結果 DTO（Write Result / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Ved + Result} 寫入端結果命名規範，專責回傳 {@code UpdatePatternRuleUseCase}
 * 更新完成後之規則摘要，與查詢端 {@link PatternRuleGottenResult} 分離。
 *
 * @param ruleId               規則唯一識別碼
 * @param ruleCode             唯一業務規則代碼
 * @param region               適用區域標籤
 * @param category             規則群組分類
 * @param sensitivityType      歸屬之機敏資料大類
 * @param regexPattern         Google RE2/J 語法正則表達式
 * @param validatorType        第二段驗證器代碼
 * @param validatorConfig      驗證器動態參數設定
 * @param baseScore            第一段格式初篩基礎分數（0.0 ~ 1.0）
 * @param validationBoostScore 第二段演算法校驗通過加分（0.0 ~ 1.0）
 * @param contextBoostScore    第三段上下文視窗關鍵字加分（0.0 ~ 1.0）
 * @param contextKeywords      預設上下文關聯關鍵字清單
 * @param builtIn              是否為系統預載內建規則
 * @param enabled              是否啟用此規則
 * @param updatedAt            最後異動時間戳記（UTC）
 */
public record PatternRuleUpdatedResult(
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
