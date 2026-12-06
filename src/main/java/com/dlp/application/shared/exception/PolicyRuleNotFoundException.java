package com.dlp.application.shared.exception;

/**
 * 查無指定策略級規則覆寫設定時拋出之應用層業務例外。
 * <p>
 * 通常由 {@code DeletePolicyRuleUseCase} 於嘗試移除不存在之策略覆寫規則時拋出，
 * 表現層全域例外處理器將其對應為 HTTP 404（{@code DLP_POLICY_RULE_NOT_FOUND}）。
 */
public class PolicyRuleNotFoundException extends RuntimeException {

    /**
     * 建立查無策略規則覆寫例外。
     *
     * @param message 描述策略識別碼與機敏大類的錯誤訊息
     */
    public PolicyRuleNotFoundException(String message) {
        super(message);
    }
}
