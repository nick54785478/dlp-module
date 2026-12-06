package com.dlp.application.shared.query;

import com.dlp.application.shared.vo.DictionaryKeywordId;

/**
 * 查詢單筆敏感詞彙查詢物件（CQRS Query - Pure Data Carrier）。
 *
 * @param keywordId 敏感詞彙唯一識別碼
 */
public record GetDictionaryKeywordQuery(
        DictionaryKeywordId keywordId
) {
}
