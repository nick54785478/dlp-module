package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import java.util.Set;

/**
 * 更新 DLP 防護策略命令物件（Command）。
 * <p>
 * 封裝異動既有防護策略之欄位參數，傳遞至 {@code UpdatePolicyUseCase}。
 *
 * @param policyId      目標防護策略識別碼
 * @param name          更新後策略名稱
 * @param description   更新後策略說明
 * @param enabled       是否啟用此策略
 * @param enabledTypes  啟用偵測的機敏資料分類集合
 * @param riskThreshold 風險處置閾值設定
 * @param defaultAction 預設處置動作
 * @param maskingMode   無金鑰不可逆遮罩模式
 */
public record UpdatePolicyCommand(
        PolicyId policyId,
        String name,
        String description,
        boolean enabled,
        Set<SensitivityType> enabledTypes,
        RiskThreshold riskThreshold,
        DispositionAction defaultAction,
        MaskingMode maskingMode
) {
}
