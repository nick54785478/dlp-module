package com.dlp.application.shared.view;

import java.util.List;

/**
 * EDM 指紋庫多條件分頁檢索投影視圖（View Projection，Pure Data Carrier）。
 *
 * @param items      本頁 EDM 指紋視圖清單
 * @param totalCount 符合條件之總筆數
 * @param page       目前頁碼（從 0 開始）
 * @param size       每頁筆數
 * @param totalPages 總頁數
 */
public record EdmFingerprintSearchedView(
        List<EdmFingerprintGottenView> items,
        long totalCount,
        int page,
        int size,
        int totalPages
) {
}
