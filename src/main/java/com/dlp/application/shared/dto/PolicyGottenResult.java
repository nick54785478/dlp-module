package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.Set;

/**
 * 單一 DLP 防護策略 DTO（Pure Data Carrier）。
 * <p>
 * 作為應用層內部與持久化埠之間傳遞策略資料的純資料載體，不包含任何轉換邏輯。
 *
 * @param policyId      策略唯一識別碼
 * @param name          策略名稱
 * @param description   策略說明
 * @param enabled       策略是否啟用
 * @param enabledTypes  啟用偵測的機敏資料分類集合
 * @param riskThreshold 風險處置閾值設定
 * @param defaultAction 預設處置動作
 * @param maskingMode   無金鑰不可逆遮罩模式
 * @param updatedAt     最後更新時間
 */
public record PolicyGottenResult(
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
