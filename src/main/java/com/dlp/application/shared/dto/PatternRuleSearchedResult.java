package com.dlp.application.shared.dto;

import java.util.List;

/**
 * L1 正則偵測規則檢索結果集合（DTO / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Searched + Result} 命名規範，承載符合條件的規則清單與總筆數。
 *
 * @param items      符合條件之規則清單
 * @param totalCount 符合條件之規則總筆數
 */
public record PatternRuleSearchedResult(
        List<PatternRuleGottenResult> items,
        int totalCount
) {
}
