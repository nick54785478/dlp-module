package com.dlp.application.shared.exception;

/**
 * 查無指定敏感詞彙時拋出之應用層業務例外。
 * <p>
 * 表現層全域例外處理器將其對應為 HTTP 404（{@code DLP_DICTIONARY_KEYWORD_NOT_FOUND}）。
 */
public class DictionaryKeywordNotFoundException extends RuntimeException {

    /**
     * 建立查無敏感詞彙例外。
     *
     * @param message 描述遺失識別碼之錯誤訊息
     */
    public DictionaryKeywordNotFoundException(String message) {
        super(message);
    }
}
