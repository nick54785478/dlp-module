package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.Set;

/**
 * DLP 防護策略更新完成結果 DTO（Write Result / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Ved + Result} 寫入端結果命名規範，專責回傳 {@code UpdatePolicyUseCase}
 * 更新完成後之策略摘要，與查詢端 {@link PolicyGottenResult} 分離。
 *
 * @param policyId      策略唯一識別碼
 * @param name          更新後之策略名稱
 * @param description   更新後之策略說明
 * @param enabled       策略是否啟用
 * @param enabledTypes  啟用偵測的機敏資料分類集合
 * @param riskThreshold 風險處置閾值設定
 * @param defaultAction 預設處置動作
 * @param maskingMode   無金鑰不可逆遮罩模式
 * @param updatedAt     最後更新時間（UTC）
 */
public record PolicyUpdatedResult(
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
