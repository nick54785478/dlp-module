package com.dlp.application.shared.dto;

import java.util.List;

/**
 * DLP 防護策略檢索結果集合 DTO（Pure Data Carrier）。
 * <p>
 * 承載依條件查詢後取得的多筆防護策略資料與總筆數，嚴格維持純資料載體職責。
 *
 * @param items      符合條件的策略清單
 * @param totalCount 符合條件的策略總筆數
 */
public record PolicySearchedResult(
        List<PolicyGottenResult> items,
        int totalCount
) {
}
