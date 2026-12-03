package com.dlp.infrastructure.persistence.rule.repository;

import com.dlp.infrastructure.persistence.rule.entity.PolicyRuleEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * DLP 防護策略規則明細 Spring Data JPA 儲存庫。
 * <p>
 * 負責存取隸屬於指定防護策略的細粒度偵測規則與上下文加權設定。
 */
public interface PolicyRuleJpaRepository extends JpaRepository<PolicyRuleEntity, String> {

    /**
     * 依防護策略識別碼查詢該策略下所有規則明細。
     *
     * @param policyId 防護策略識別碼
     * @return 規則明細清單
     */
    List<PolicyRuleEntity> findByPolicyId(String policyId);

    /**
     * 刪除指定防護策略下的所有規則明細。
     *
     * @param policyId 防護策略識別碼
     */
    void deleteByPolicyId(String policyId);
}
