package com.dlp.application.shared.vo;

/**
 * 敏感詞典詞彙唯一識別碼實質物件（Value Object）。
 *
 * @param value 詞彙識別碼字串（不可為空白）
 */
public record DictionaryKeywordId(String value) {

    /**
     * 建立詞彙識別碼並檢核不可為空白。
     *
     * @param value 詞彙識別碼字串
     * @throws IllegalArgumentException 當識別碼為 null 或空白時拋出
     */
    public DictionaryKeywordId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("keywordId must not be null or blank");
        }
        value = value.trim();
    }
}
