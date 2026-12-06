package com.dlp.application.shared.view;

import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 單筆 L1 正則偵測規則唯讀投影視圖（CQRS Read Projection / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Gotten + View} 命名規範，由 {@code PatternRuleDtoAssembler} 負責自 DTO 組裝。
 *
 * @param ruleId               規則唯一識別碼字串
 * @param ruleCode             唯一業務規則代碼
 * @param region               適用區域標籤
 * @param category             規則群組分類
 * @param sensitivityType      歸屬之機敏資料大類
 * @param regexPattern         Google RE2/J 語法正則表達式
 * @param validatorType        開放式驗證器代碼
 * @param validatorConfig      驗證器參數設定映射
 * @param baseScore            第一段基礎分數
 * @param validationBoostScore 第二段校驗加分
 * @param contextBoostScore    第三段上下文加分
 * @param contextKeywords      預設上下文關聯關鍵字清單
 * @param builtIn              是否為系統預載內建規則
 * @param enabled              是否啟用
 * @param updatedAt            最後更新時間（UTC）
 */
public record PatternRuleGottenView(
        String ruleId,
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
