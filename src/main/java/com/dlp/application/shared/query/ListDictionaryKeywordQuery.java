package com.dlp.application.shared.query;

/**
 * 複合檢索敏感詞典清單查詢物件（CQRS Query - Pure Data Carrier）。
 *
 * @param enabledOnly 是否僅查詢啟用中之詞彙
 * @param category    業務分類篩選條件（選填，不分大小寫精準比對）
 * @param keyword     詞彙或說明模糊檢索關鍵字（選填）
 */
public record ListDictionaryKeywordQuery(
        boolean enabledOnly,
        String category,
        String keyword
) {
}
