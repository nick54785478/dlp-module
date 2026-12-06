package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.PolicyRuleRepositoryPort;
import com.dlp.application.shared.dto.PolicyRuleOverrideGottenResult;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RuleId;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.persistence.rule.entity.PolicyRuleEntity;
import com.dlp.infrastructure.persistence.rule.repository.PolicyRuleJpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 策略級規則覆寫持久化出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link PolicyRuleRepositoryPort}，負責協調 {@link PolicyRuleJpaRepository} 與充血實體
 * {@link PolicyRuleEntity}；內建以 {@code policyId} 為鍵的輕量 {@link ConcurrentHashMap} 快取，
 * 使高併發 L1 掃描期零重複 DB 查詢，並於寫入或刪除異動時立即淘汰對應策略快取項目。
 */
@Component
public class PolicyRuleRepositoryAdapter implements PolicyRuleRepositoryPort {

    private final PolicyRuleJpaRepository policyRuleJpaRepository;
    private final ConcurrentHashMap<String, List<PolicyRuleOverrideGottenResult>> policyCache = new ConcurrentHashMap<>();

    /**
     * 建立策略級規則覆寫持久化適配器。
     *
     * @param policyRuleJpaRepository 策略規則明細 Spring Data JPA 儲存庫
     */
    public PolicyRuleRepositoryAdapter(PolicyRuleJpaRepository policyRuleJpaRepository) {
        this.policyRuleJpaRepository = Objects.requireNonNull(
                policyRuleJpaRepository, "policyRuleJpaRepository must not be null");
    }

    /**
     * 儲存或更新策略級規則覆寫，並於落盤後立即淘汰所屬策略之記憶體快取。
     *
     * @param override 欲儲存之策略規則覆寫 DTO
     * @return 儲存完成之最新策略規則覆寫 DTO
     */
    @Override
    public PolicyRuleOverrideGottenResult save(PolicyRuleOverrideGottenResult override) {
        Objects.requireNonNull(override, "override must not be null");
        String policyIdValue = override.policyId().value();
        String typeName = override.sensitivityType().name();
        Instant timestamp = override.updatedAt() == null ? Instant.now() : override.updatedAt();

        PolicyRuleEntity entity = policyRuleJpaRepository
                .findByPolicyIdAndSensitivityType(policyIdValue, typeName)
                .map(existing -> applyUpdate(existing, override, timestamp))
                .orElseGet(() -> PolicyRuleEntity.create(
                        override.ruleId().value(),
                        policyIdValue,
                        typeName,
                        override.enabled(),
                        override.baseScore(),
                        override.validationBoostScore(),
                        override.contextKeywords(),
                        override.contextBoostScore(),
                        timestamp
                ));

        PolicyRuleEntity saved = policyRuleJpaRepository.saveAndFlush(entity);
        policyCache.remove(policyIdValue);
        return toResult(saved);
    }

    /**
     * 查詢指定策略下所有規則覆寫設定（優先讀取策略級記憶體快取）。
     *
     * @param policyId 防護策略識別碼
     * @return 不可變之規則覆寫 DTO 清單
     */
    @Override
    public List<PolicyRuleOverrideGottenResult> findByPolicyId(PolicyId policyId) {
        Objects.requireNonNull(policyId, "policyId must not be null");
        String key = policyId.value();
        return policyCache.computeIfAbsent(key, id ->
                policyRuleJpaRepository.findByPolicyIdOrderBySensitivityTypeAsc(id).stream()
                        .map(this::toResult)
                        .toList()
        );
    }

    /**
     * 依策略識別碼與機敏大類查詢單筆規則覆寫設定。
     *
     * @param policyId        防護策略識別碼
     * @param sensitivityType 機敏資料大類
     * @return 對應之規則覆寫 DTO
     */
    @Override
    public Optional<PolicyRuleOverrideGottenResult> findByPolicyIdAndSensitivityType(
            PolicyId policyId,
            SensitivityType sensitivityType
    ) {
        Objects.requireNonNull(policyId, "policyId must not be null");
        Objects.requireNonNull(sensitivityType, "sensitivityType must not be null");
        return policyRuleJpaRepository
                .findByPolicyIdAndSensitivityType(policyId.value(), sensitivityType.name())
                .map(this::toResult);
    }

    /**
     * 刪除指定策略下特定機敏大類的規則覆寫設定並淘汰快取。
     *
     * @param policyId        防護策略識別碼
     * @param sensitivityType 機敏資料大類
     */
    @Override
    public void deleteByPolicyIdAndSensitivityType(PolicyId policyId, SensitivityType sensitivityType) {
        Objects.requireNonNull(policyId, "policyId must not be null");
        Objects.requireNonNull(sensitivityType, "sensitivityType must not be null");
        policyRuleJpaRepository.deleteByPolicyIdAndSensitivityType(policyId.value(), sensitivityType.name());
        policyRuleJpaRepository.flush();
        policyCache.remove(policyId.value());
    }

    /**
     * 清除所有策略覆寫記憶體快取（供外部管理或測試重置環境使用）。
     */
    public void clearCache() {
        policyCache.clear();
    }

    private static PolicyRuleEntity applyUpdate(
            PolicyRuleEntity existing,
            PolicyRuleOverrideGottenResult override,
            Instant timestamp
    ) {
        existing.updateScoring(
                override.baseScore(),
                override.validationBoostScore(),
                override.contextBoostScore(),
                timestamp
        );
        existing.replaceContextKeywords(override.contextKeywords(), timestamp);
        if (override.enabled()) {
            existing.enable(timestamp);
        } else {
            existing.disable(timestamp);
        }
        return existing;
    }

    private PolicyRuleOverrideGottenResult toResult(PolicyRuleEntity entity) {
        return new PolicyRuleOverrideGottenResult(
                new RuleId(entity.getRuleId()),
                new PolicyId(entity.getPolicyId()),
                SensitivityType.valueOf(entity.getSensitivityType()),
                entity.isEnabled(),
                entity.getBaseScore(),
                entity.getValidationBoostScore(),
                entity.getContextBoostScore(),
                entity.getContextKeywords(),
                entity.getUpdatedAt()
        );
    }
}
