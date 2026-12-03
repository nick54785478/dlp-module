package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import java.util.Set;

/**
 * 建立 DLP 防護策略命令物件（Command）。
 * <p>
 * 封裝建立新防護策略所需的規則類別、風險閾值與處置方式，傳遞至 {@code CreatePolicyUseCase}。
 *
 * @param name          策略名稱
 * @param description   策略說明
 * @param enabled       建立後是否立即啟用
 * @param enabledTypes  啟用偵測的機敏資料分類集合
 * @param riskThreshold 風險處置閾值設定（Audit / Mask / Block）
 * @param defaultAction 預設處置動作
 * @param maskingMode   無金鑰不可逆遮罩模式
 */
public record CreatePolicyCommand(
        String name,
        String description,
        boolean enabled,
        Set<SensitivityType> enabledTypes,
        RiskThreshold riskThreshold,
        DispositionAction defaultAction,
        MaskingMode maskingMode
) {
}
