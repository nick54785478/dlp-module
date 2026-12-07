package com.dlp.application.shared.dto;

import java.util.List;

/**
 * 分頁檢索 EDM 指紋庫結果 DTO（Pure Data Carrier）。
 *
 * @param items      本頁符合條件之 EDM 指紋清單
 * @param totalCount 符合條件之總筆數
 * @param page       目前頁碼（從 0 開始）
 * @param size       每頁筆數
 * @param totalPages 總頁數
 */
public record EdmFingerprintSearchedResult(
        List<EdmFingerprintGottenResult> items,
        long totalCount,
        int page,
        int size,
        int totalPages
) {
}
