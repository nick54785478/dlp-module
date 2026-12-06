package com.dlp.application.shared.view;

import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.List;

/**
 * 單筆策略級規則覆寫唯讀投影視圖（Projection View - Pure Data Carrier）。
 * <p>
 * 供應用層讀取端查詢使用，所有欄位皆為扁平化值型別，由 {@code PolicyRuleDtoAssembler} 組裝產出。
 *
 * @param ruleId               策略覆寫規則唯一識別碼
 * @param policyId             所屬防護策略識別碼
 * @param sensitivityType      套用覆寫之機敏資料大類
 * @param enabled              於該策略下是否啟用此大類偵測
 * @param baseScore            第一段格式初篩覆寫基礎分數（0.0 ~ 1.0）
 * @param validationBoostScore 第二段演算法校驗覆寫加權分數（0.0 ~ 1.0）
 * @param contextBoostScore    第三段上下文關鍵字覆寫加權分數（0.0 ~ 1.0）
 * @param contextKeywords      策略專屬上下文關鍵字清單（空清單表示沿用全域預設）
 * @param updatedAt            最後異動時間（UTC）
 */
public record PolicyRuleOverrideGottenView(
        String ruleId,
        String policyId,
        SensitivityType sensitivityType,
        boolean enabled,
        double baseScore,
        double validationBoostScore,
        double contextBoostScore,
        List<String> contextKeywords,
        Instant updatedAt
) {
}
