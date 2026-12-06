package com.dlp.infrastructure.external.semantic.exception;

/**
 * 本地 Ollama 語意複檢呼叫、逾時或回應解析失敗時拋出之基礎設施例外。
 * <p>
 * 由 {@code SemanticReviewerAdapter} 捕捉並依 {@code FailureStrategy} 決定執行
 * {@code DEGRADE_SKIP}（降級放行）或 {@code FAIL_CLOSED_BLOCK}（安全阻斷）。
 */
public class SemanticReviewException extends RuntimeException {

    /**
     * 建立語意複檢例外。
     *
     * @param message 錯誤描述
     */
    public SemanticReviewException(String message) {
        super(message);
    }

    /**
     * 建立含根本原因之語意複檢例外。
     *
     * @param message 錯誤描述
     * @param cause   底層例外
     */
    public SemanticReviewException(String message, Throwable cause) {
        super(message, cause);
    }
}
