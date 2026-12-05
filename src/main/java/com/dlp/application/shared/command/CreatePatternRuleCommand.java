package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.SensitivityType;
import java.util.List;
import java.util.Map;

/**
 * 建立自訂 L1 正則偵測規則命令物件（CQRS Command）。
 * <p>
 * 嚴格遵守 {@code V + N + Command} 命名規範，支援以開放式 {@code validatorType} 代碼與
 * 參數化 {@code validatorConfig} 動態組裝驗證器（Function Configurable）。
 *
 * @param ruleCode             唯一業務規則代碼
 * @param region               適用區域標籤
 * @param category             規則群組分類
 * @param sensitivityType      歸屬之機敏資料大類
 * @param regexPattern         Google RE2/J 語法正則表達式
 * @param validatorType        開放式驗證器代碼（須已註冊於驗證器註冊表）
 * @param validatorConfig      驗證器動態參數設定（可為 {@code null} 或空 Map）
 * @param baseScore            第一段基礎分數（0.0 ~ 1.0）
 * @param validationBoostScore 第二段演算法校驗加分（0.0 ~ 1.0）
 * @param contextBoostScore    第三段上下文關鍵字加分（0.0 ~ 1.0）
 * @param contextKeywords      預設上下文關聯關鍵字清單
 * @param enabled              建立後是否立即啟用
 */
public record CreatePatternRuleCommand(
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
        boolean enabled
) {
}
