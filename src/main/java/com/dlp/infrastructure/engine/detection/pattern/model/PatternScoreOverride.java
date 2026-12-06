package com.dlp.infrastructure.engine.detection.pattern.model;

import java.util.List;

/**
 * 策略級 L1 正則規則評分與上下文關鍵字覆寫規格（Pure Data Carrier）。
 * <p>
 * 作為引擎內部不可變覆寫載體，傳遞單一 {@code SensitivityType} 在特定策略下的覆寫設定：
 * <ul>
 *   <li>{@code enabled = false}：於該次掃描直接略過此機敏大類之所有正則規則。</li>
 *   <li>{@code enabled = true}：取代規則之三段評分權重；當 {@code contextKeywords} 非空時取代全域關鍵字，
 *       為空清單時沿用全域正則規則預設關鍵字。</li>
 * </ul>
 *
 * @param enabled              於本次策略掃描中是否啟用此機敏大類
 * @param baseScore            覆寫之第一段格式初篩基礎分數（0.0 ~ 1.0）
 * @param validationBoostScore 覆寫之第二段演算法校驗加權分數（0.0 ~ 1.0）
 * @param contextBoostScore    覆寫之第三段上下文關鍵字加權分數（0.0 ~ 1.0）
 * @param contextKeywords      策略專屬上下文關鍵字清單（空清單代表沿用全域預設）
 */
public record PatternScoreOverride(
        boolean enabled,
        double baseScore,
        double validationBoostScore,
        double contextBoostScore,
        List<String> contextKeywords
) {

    /**
     * 建立不可變覆寫規格並確保關鍵字清單不為 {@code null}。
     */
    public PatternScoreOverride {
        contextKeywords = contextKeywords == null ? List.of() : List.copyOf(contextKeywords);
    }
}
