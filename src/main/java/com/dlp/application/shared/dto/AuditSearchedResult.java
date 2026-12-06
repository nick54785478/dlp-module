package com.dlp.application.shared.dto;

import java.util.List;

/**
 * 分頁去敏稽核紀錄檢索結果資料傳輸物件（DTO - Pure Data Carrier）。
 *
 * @param items      當前頁之去敏稽核紀錄清單
 * @param totalCount 符合查詢條件之總筆數
 * @param page       當前 0-based 頁碼
 * @param size       每頁筆數上限
 * @param totalPages 總頁數
 */
public record AuditSearchedResult(
        List<AuditGottenResult> items,
        long totalCount,
        int page,
        int size,
        int totalPages
) {
}
