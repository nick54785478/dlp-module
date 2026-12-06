package com.dlp.application.shared.dto;

import java.util.List;

/**
 * 敏感詞典檢索結果資料傳輸物件（DTO - Pure Data Carrier）。
 *
 * @param items      符合檢索條件之敏感詞彙 DTO 清單
 * @param totalCount 總筆數
 */
public record DictionaryKeywordSearchedResult(
        List<DictionaryKeywordGottenResult> items,
        int totalCount
) {
}
