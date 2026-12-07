package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.PolicyRepositoryPort;
import com.dlp.application.shared.command.SavePolicyCommand;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.dto.PolicySearchedResult;
import com.dlp.application.shared.query.ListPolicyQuery;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.persistence.policy.entity.PolicyEntity;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * DLP 防護策略持久化出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link PolicyRepositoryPort}，負責協調 {@link PolicyJpaRepository} 與充血模型
 * {@link PolicyEntity}，並於基礎設施邊界完成 ORM 實體與應用層 DTO 之間的轉換，
 * 確保資料庫實作細節不外洩至應用層。
 */
@Component
public class PolicyRepositoryAdapter implements PolicyRepositoryPort {

    private final PolicyJpaRepository policyJpaRepository;

    /**
     * 建立防護策略持久化適配器。
     *
     * @param policyJpaRepository 防護策略 Spring Data JPA 儲存庫
     */
    public PolicyRepositoryAdapter(PolicyJpaRepository policyJpaRepository) {
        this.policyJpaRepository = Objects.requireNonNull(policyJpaRepository, "policyJpaRepository must not be null");
    }

    /**
     * 儲存或更新一筆防護策略；若識別碼已存在則透過充血行為方法執行更新以保留既有預設旗標與建立時間。
     *
     * @param command 待儲存的防護策略寫入命令
     */
    @Override
    public void save(SavePolicyCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Instant timestamp = command.updatedAt() == null ? Instant.now() : command.updatedAt();
        List<String> typeNames = command.enabledTypes() == null
                ? List.of()
                : command.enabledTypes().stream().map(Enum::name).toList();

        PolicyEntity entity = policyJpaRepository.findById(command.policyId().value())
                .map(existing -> updateExisting(existing, command, typeNames, timestamp))
                .orElseGet(() -> PolicyEntity.create(
                        command.policyId().value(),
                        command.name(),
                        command.description(),
                        command.enabled(),
                        false,
                        typeNames,
                        command.riskThreshold().auditThreshold(),
                        command.riskThreshold().maskThreshold(),
                        command.riskThreshold().blockThreshold(),
                        command.defaultAction().name(),
                        command.maskingMode().name(),
                        timestamp
                ));

        policyJpaRepository.saveAndFlush(entity);
    }

    /**
     * 依策略識別碼查詢單一防護策略。
     *
     * @param policyId 策略唯一識別碼
     * @return 查詢結果 DTO，查無資料回傳 {@link Optional#empty()}
     */
    @Override
    public Optional<PolicyGottenResult> findById(PolicyId policyId) {
        Objects.requireNonNull(policyId, "policyId must not be null");
        return policyJpaRepository.findById(policyId.value()).map(this::toResult);
    }

    /**
     * 取得目前系統啟用中之預設防護策略。
     *
     * @return 預設防護策略 DTO
     */
    @Override
    public Optional<PolicyGottenResult> findDefaultPolicy() {
        return policyJpaRepository.findFirstByDefaultPolicyTrueAndEnabledTrue().map(this::toResult);
    }

    /**
     * 依啟用旗標與關鍵字檢索符合條件之防護策略清單。
     *
     * @param query 檢索查詢條件
     * @return 符合條件之防護策略集合 DTO
     */
    @Override
    public PolicySearchedResult search(ListPolicyQuery query) {
        List<PolicyEntity> candidates = (query != null && query.enabledOnly())
                ? policyJpaRepository.findByEnabledTrue()
                : policyJpaRepository.findAll();

        String normalizedKeyword = (query == null || query.keyword() == null || query.keyword().isBlank())
                ? null
                : query.keyword().trim().toLowerCase(Locale.ROOT);

        List<PolicyGottenResult> matched = candidates.stream()
                .filter(entity -> matchesKeyword(entity, normalizedKeyword))
                .map(this::toResult)
                .toList();

        return new PolicySearchedResult(matched, matched.size());
    }

    /**
     * 檢查指定策略名稱是否已被使用。
     *
     * @param name 策略名稱
     * @return {@code true} 表示已存在同名策略
     */
    @Override
    public boolean existsByName(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        return policyJpaRepository.existsByName(name.trim());
    }

    private PolicyEntity updateExisting(
            PolicyEntity existing,
            SavePolicyCommand command,
            List<String> typeNames,
            Instant timestamp
    ) {
        existing.updateConfiguration(
                command.name(),
                command.description(),
                typeNames,
                command.riskThreshold().auditThreshold(),
                command.riskThreshold().maskThreshold(),
                command.riskThreshold().blockThreshold(),
                command.defaultAction().name(),
                command.maskingMode().name(),
                timestamp
        );
        if (command.enabled()) {
            existing.enable(timestamp);
        } else {
            existing.disable(timestamp);
        }
        return existing;
    }

    private boolean matchesKeyword(PolicyEntity entity, String normalizedKeyword) {
        if (normalizedKeyword == null) {
            return true;
        }
        String name = entity.getName() == null ? "" : entity.getName().toLowerCase(Locale.ROOT);
        String desc = entity.getDescription() == null ? "" : entity.getDescription().toLowerCase(Locale.ROOT);
        return name.contains(normalizedKeyword) || desc.contains(normalizedKeyword);
    }

    private PolicyGottenResult toResult(PolicyEntity entity) {
        Set<SensitivityType> types = new LinkedHashSet<>();
        for (String code : entity.getEnabledSensitivityTypes()) {
            types.add(SensitivityType.valueOf(code));
        }
        return new PolicyGottenResult(
                new PolicyId(entity.getPolicyId()),
                entity.getName(),
                entity.getDescription(),
                entity.isEnabled(),
                Set.copyOf(types),
                new RiskThreshold(
                        entity.getAuditThreshold(),
                        entity.getMaskThreshold(),
                        entity.getBlockThreshold()
                ),
                DispositionAction.valueOf(entity.getDefaultAction()),
                MaskingMode.valueOf(entity.getMaskingMode()),
                entity.getUpdatedAt()
        );
    }
}
