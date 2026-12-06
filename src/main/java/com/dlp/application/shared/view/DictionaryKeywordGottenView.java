package com.dlp.application.shared.view;

import java.time.Instant;

/**
 * 單筆敏感詞彙唯讀投影視圖（Projection View - Pure Data Carrier）。
 *
 * @param keywordId       詞彙唯一識別碼
 * @param keyword         原始顯示詞彙
 * @param category        詞彙業務分類
 * @param confidenceScore 命中信心分數（0.0 ~ 1.0）
 * @param description     詞彙說明
 * @param builtIn         是否為系統預載內建詞彙
 * @param enabled         是否啟用
 * @param updatedAt       最後異動時間（UTC）
 */
public record DictionaryKeywordGottenView(
        String keywordId,
        String keyword,
        String category,
        double confidenceScore,
        String description,
        boolean builtIn,
        boolean enabled,
        Instant updatedAt
) {
}
