package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.Set;

/**
 * 持久化寫入 DLP 防護策略命令物件（Outbound Write Command）。
 * <p>
 * 傳遞至 {@code PolicyRepositoryPort} 執行防護策略的新增或更新落盤，
 * 與查詢端 {@code PolicyGottenResult} 徹底隔離。
 *
 * @param policyId      策略唯一識別碼
 * @param name          正規化後之策略名稱
 * @param description   策略說明
 * @param enabled       策略是否啟用
 * @param enabledTypes  啟用偵測的機敏資料分類集合
 * @param riskThreshold 風險處置閾值設定
 * @param defaultAction 預設處置動作
 * @param maskingMode   無金鑰不可逆遮罩模式
 * @param updatedAt     最後更新時間（UTC）
 */
public record SavePolicyCommand(
        PolicyId policyId,
        String name,
        String description,
        boolean enabled,
        Set<SensitivityType> enabledTypes,
        RiskThreshold riskThreshold,
        DispositionAction defaultAction,
        MaskingMode maskingMode,
        Instant updatedAt
) {
}
