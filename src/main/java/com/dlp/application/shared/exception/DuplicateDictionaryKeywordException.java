package com.dlp.application.shared.exception;

/**
 * 嘗試新增重複敏感詞彙（不分大小寫）時拋出之應用層業務例外。
 * <p>
 * 表現層全域例外處理器將其對應為 HTTP 409（{@code DLP_DICTIONARY_KEYWORD_CONFLICT}）。
 */
public class DuplicateDictionaryKeywordException extends RuntimeException {

    /**
     * 建立敏感詞彙重複例外。
     *
     * @param keyword 發生重複之敏感詞彙原文
     */
    public DuplicateDictionaryKeywordException(String keyword) {
        super("Dictionary keyword already exists: " + keyword);
    }
}
