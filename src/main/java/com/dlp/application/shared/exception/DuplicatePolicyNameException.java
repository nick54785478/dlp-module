package com.dlp.application.shared.exception;

/**
 * DLP 防護策略名稱重複異常。
 * <p>
 * 當建立新策略或更新策略名稱時，系統中已存在相同名稱的防護策略時拋出。
 */
public class DuplicatePolicyNameException extends RuntimeException {

    /**
     * 以重複的策略名稱建立異常。
     *
     * @param policyName 重複的防護策略名稱
     */
    public DuplicatePolicyNameException(String policyName) {
        super("DLP policy name already exists: " + policyName);
    }
}
