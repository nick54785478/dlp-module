package com.dlp.application.shared.view;

import java.util.List;

/**
 * 敏感詞典清單唯讀投影視圖（Projection View - Pure Data Carrier）。
 *
 * @param items      敏感詞彙唯讀視圖清單
 * @param totalCount 總筆數
 */
public record DictionaryKeywordSearchedView(
        List<DictionaryKeywordGottenView> items,
        int totalCount
) {
}
