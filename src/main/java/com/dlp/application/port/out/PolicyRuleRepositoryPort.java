package com.dlp.application.port.out;

import com.dlp.application.shared.command.SavePolicyRuleCommand;
import com.dlp.application.shared.dto.PolicyRuleOverrideGottenResult;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;
import java.util.List;
import java.util.Optional;

/**
 * 策略級規則覆寫持久化存取出站埠（Outbound Port）。
 * <p>
 * 負責 {@code dlp_policy_rule} 規則覆寫資料的存取與異動，隔離底層 ORM 與快取實作細節，
 * 僅透過應用層 Command、DTO 與 Value Object 溝通。
 */
public interface PolicyRuleRepositoryPort {

    /**
     * 儲存或更新一筆策略級規則覆寫（依 {@code (policyId, sensitivityType)} 唯一對應）。
     *
     * @param command 欲儲存之策略規則覆寫寫入命令
     */
    void save(SavePolicyRuleCommand command);

    /**
     * 查詢指定防護策略下的所有規則覆寫清單。
     *
     * @param policyId 防護策略識別碼
     * @return 該策略下所有規則覆寫 DTO 清單（不可為 {@code null}）
     */
    List<PolicyRuleOverrideGottenResult> findByPolicyId(PolicyId policyId);

    /**
     * 依策略識別碼與機敏大類查詢單筆規則覆寫。
     *
     * @param policyId        防護策略識別碼
     * @param sensitivityType 機敏資料大類
     * @return 對應之規則覆寫 DTO（若無覆寫則為 {@link Optional#empty()}）
     */
    Optional<PolicyRuleOverrideGottenResult> findByPolicyIdAndSensitivityType(
            PolicyId policyId,
            SensitivityType sensitivityType
    );

    /**
     * 刪除指定策略下特定機敏大類之規則覆寫設定。
     *
     * @param policyId        防護策略識別碼
     * @param sensitivityType 機敏資料大類
     */
    void deleteByPolicyIdAndSensitivityType(PolicyId policyId, SensitivityType sensitivityType);
}
