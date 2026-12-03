package com.dlp.application.shared.exception;

/**
 * 查無指定 DLP 防護策略異常。
 * <p>
 * 當查詢、更新或掃描流程指定之策略識別碼不存在，或系統尚未配置任何預設啟用策略時拋出。
 */
public class PolicyNotFoundException extends RuntimeException {

    /**
     * 以錯誤訊息建立查無策略異常。
     *
     * @param message 異常描述訊息
     */
    public PolicyNotFoundException(String message) {
        super(message);
    }
}
