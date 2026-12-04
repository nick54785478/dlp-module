package com.dlp.application.shared.exception;

import java.util.Objects;

/**
 * 文件內容擷取與安全邊界防護例外（Application Exception）。
 * <p>
 * 當待掃描檔案為空、超過體積上限、觸發 ZIP Bomb 膨脹比率防護、超過壓縮巢狀遞迴深度、
 * 超過檔案條目數上限或檔案損毀無法解析時拋出。透過明確的 {@link Reason} 列舉讓表現層可對應至
 * 標準 HTTP 狀態碼，且完全不向應用層暴露底層解析框架（如 Apache Tika）之技術例外。
 */
public class DocumentExtractionException extends RuntimeException {

    /**
     * 文件擷取失敗或觸發安全防護的原因分類
     */
    public enum Reason {
        /** 檔案位元組為空 */
        EMPTY_DOCUMENT,
        /** 檔案大小超過系統允許上限 */
        FILE_TOO_LARGE,
        /** 壓縮檔解壓縮後體積或壓縮比率異常（疑似 ZIP Bomb） */
        ZIP_BOMB_DETECTED,
        /** 壓縮檔巢狀遞迴深度超過上限 */
        MAX_NESTING_DEPTH_EXCEEDED,
        /** 壓縮檔內部條目數量超過上限 */
        MAX_ARCHIVE_ENTRIES_EXCEEDED,
        /** 檔案格式損毀或解析失敗 */
        EXTRACTION_FAILED
    }

    private final Reason reason;

    /**
     * 建立文件擷取例外。
     *
     * @param reason  失敗或安全攔截原因分類
     * @param message 錯誤描述訊息
     */
    public DocumentExtractionException(Reason reason, String message) {
        super(message);
        this.reason = Objects.requireNonNull(reason, "reason must not be null");
    }

    /**
     * 建立具底層原因鏈之文件擷取例外。
     *
     * @param reason  失敗或安全攔截原因分類
     * @param message 錯誤描述訊息
     * @param cause   底層例外原因
     */
    public DocumentExtractionException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = Objects.requireNonNull(reason, "reason must not be null");
    }

    /**
     * 取得失敗或安全防護原因分類。
     *
     * @return 原因分類列舉
     */
    public Reason getReason() {
        return reason;
    }
}
