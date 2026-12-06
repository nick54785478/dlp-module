package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;

/**
 * 移除策略級規則覆寫命令物件（CQRS Command - Pure Data Carrier）。
 * <p>
 * 刪除指定策略針對單一 {@link SensitivityType} 的覆寫設定，使該分類立即恢復沿用全域正則規則庫預設分數與關鍵字。
 *
 * @param policyId        目標防護策略識別碼
 * @param sensitivityType 欲移除覆寫之機敏資料大類
 */
public record DeletePolicyRuleCommand(
        PolicyId policyId,
        SensitivityType sensitivityType
) {
}
