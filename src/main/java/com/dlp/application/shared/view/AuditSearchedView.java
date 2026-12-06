package com.dlp.application.shared.view;

import java.util.List;

/**
 * 分頁去敏稽核紀錄檢索結果唯讀投影視圖（Projection View - Pure Data Carrier）。
 *
 * @param items      當前頁去敏稽核紀錄視圖清單
 * @param totalCount 符合條件之總筆數
 * @param page       當前 0-based 頁碼
 * @param size       每頁筆數上限
 * @param totalPages 總頁數
 */
public record AuditSearchedView(
        List<AuditGottenView> items,
        long totalCount,
        int page,
        int size,
        int totalPages
) {
}
