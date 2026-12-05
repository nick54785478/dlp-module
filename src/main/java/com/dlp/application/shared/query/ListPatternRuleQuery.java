package com.dlp.application.shared.query;

import com.dlp.application.shared.vo.SensitivityType;

/**
 * 檢索 L1 正則偵測規則清單 Query 物件（CQRS Query）。
 * <p>
 * 嚴格遵守 {@code V + N + Query} 命名規範，支援依啟用狀態、區域標籤、機敏大類與代碼關鍵字複合篩選。
 *
 * @param enabledOnly     是否僅回傳啟用中的規則
 * @param region          區域篩選條件（如 {@code TW}、{@code GLOBAL}，可為 {@code null} 表示不限）
 * @param sensitivityType 歸屬機敏大類篩選條件（可為 {@code null} 表示不限）
 * @param keyword         規則代碼或分類關鍵字模糊篩選（可為 {@code null} 表示不限）
 */
public record ListPatternRuleQuery(
        boolean enabledOnly,
        String region,
        SensitivityType sensitivityType,
        String keyword
) {
}
