package com.dlp.application.shared.exception;

/**
 * 新增或更新 L1 正則偵測規則時發生業務規則代碼（{@code ruleCode}）重複衝突之應用層異常。
 */
public class DuplicatePatternRuleCodeException extends RuntimeException {

    /**
     * 建立規則代碼重複異常。
     *
     * @param ruleCode 發生衝突的業務規則代碼
     */
    public DuplicatePatternRuleCodeException(String ruleCode) {
        super("Pattern rule code already exists: " + ruleCode);
    }
}
