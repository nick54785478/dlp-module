package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.PatternRuleRepositoryPort;
import com.dlp.application.shared.command.SavePatternRuleCommand;
import com.dlp.application.shared.dto.PatternRuleGottenResult;
import com.dlp.application.shared.dto.PatternRuleSearchedResult;
import com.dlp.application.shared.query.ListPatternRuleQuery;
import com.dlp.application.shared.vo.RuleId;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.persistence.patternrule.entity.PatternRuleEntity;
import com.dlp.infrastructure.persistence.patternrule.repository.PatternRuleJpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * L1 正則偵測規則持久化出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link PatternRuleRepositoryPort}，負責協調 {@link PatternRuleJpaRepository} 與充血模型
 * {@link PatternRuleEntity}，於基礎設施邊界隔離 ORM 細節與應用層 DTO 轉換。
 */
@Component
public class PatternRuleRepositoryAdapter implements PatternRuleRepositoryPort {

    private final PatternRuleJpaRepository patternRuleJpaRepository;

    /**
     * 建立正則偵測規則持久化適配器。
     *
     * @param patternRuleJpaRepository 正則規則 Spring Data JPA 儲存庫
     */
    public PatternRuleRepositoryAdapter(PatternRuleJpaRepository patternRuleJpaRepository) {
        this.patternRuleJpaRepository = Objects.requireNonNull(
                patternRuleJpaRepository, "patternRuleJpaRepository must not be null");
    }

    @Override
    public void save(SavePatternRuleCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Instant timestamp = command.updatedAt() == null ? Instant.now() : command.updatedAt();
        PatternRuleEntity entity = patternRuleJpaRepository.findById(command.ruleId().value())
                .map(existing -> {
                    existing.updateDefinition(
                            command.region(),
                            command.category(),
                            command.sensitivityType().name(),
                            command.regexPattern(),
                            command.validatorType(),
                            command.validatorConfig(),
                            command.baseScore(),
                            command.validationBoostScore(),
                            command.contextBoostScore(),
                            command.contextKeywords(),
                            command.enabled(),
                            timestamp
                    );
                    return existing;
                })
                .orElseGet(() -> PatternRuleEntity.create(
                        command.ruleId().value(),
                        command.ruleCode(),
                        command.region(),
                        command.category(),
                        command.sensitivityType().name(),
                        command.regexPattern(),
                        command.validatorType(),
                        command.validatorConfig(),
                        command.baseScore(),
                        command.validationBoostScore(),
                        command.contextBoostScore(),
                        command.contextKeywords(),
                        command.builtIn(),
                        command.enabled(),
                        timestamp
                ));
        patternRuleJpaRepository.saveAndFlush(entity);
    }

    @Override
    public Optional<PatternRuleGottenResult> findById(RuleId ruleId) {
        Objects.requireNonNull(ruleId, "ruleId must not be null");
        return patternRuleJpaRepository.findById(ruleId.value()).map(this::toResult);
    }

    @Override
    public boolean existsByRuleCode(String ruleCode) {
        if (ruleCode == null || ruleCode.isBlank()) {
            return false;
        }
        return patternRuleJpaRepository.existsByRuleCode(ruleCode.trim().toUpperCase(Locale.ROOT));
    }

    @Override
    public PatternRuleSearchedResult search(ListPatternRuleQuery query) {
        List<PatternRuleEntity> all = patternRuleJpaRepository.findAllByOrderByBuiltInDescRuleCodeAsc();
        String regionFilter = normalizeFilter(query == null ? null : query.region());
        String keywordFilter = normalizeFilter(query == null ? null : query.keyword());
        SensitivityType typeFilter = query == null ? null : query.sensitivityType();
        boolean enabledOnly = query != null && query.enabledOnly();

        List<PatternRuleGottenResult> matched = all.stream()
                .filter(e -> !enabledOnly || e.isEnabled())
                .filter(e -> regionFilter == null || e.getRegion().equalsIgnoreCase(regionFilter))
                .filter(e -> typeFilter == null || e.getSensitivityType().equals(typeFilter.name()))
                .filter(e -> matchesKeyword(e, keywordFilter))
                .map(this::toResult)
                .toList();
        return new PatternRuleSearchedResult(matched, matched.size());
    }

    @Override
    public List<PatternRuleGottenResult> findAllEnabled() {
        return patternRuleJpaRepository.findByEnabledTrueOrderByRuleCodeAsc().stream()
                .map(this::toResult)
                .toList();
    }

    private boolean matchesKeyword(PatternRuleEntity entity, String keywordFilter) {
        if (keywordFilter == null) {
            return true;
        }
        String lower = keywordFilter.toLowerCase(Locale.ROOT);
        return entity.getRuleCode().toLowerCase(Locale.ROOT).contains(lower)
                || entity.getCategory().toLowerCase(Locale.ROOT).contains(lower)
                || entity.getSensitivityType().toLowerCase(Locale.ROOT).contains(lower)
                || entity.getRegion().toLowerCase(Locale.ROOT).contains(lower);
    }

    private static String normalizeFilter(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private PatternRuleGottenResult toResult(PatternRuleEntity entity) {
        return new PatternRuleGottenResult(
                new RuleId(entity.getRuleId()),
                entity.getRuleCode(),
                entity.getRegion(),
                entity.getCategory(),
                SensitivityType.valueOf(entity.getSensitivityType()),
                entity.getRegexPattern(),
                entity.getValidatorType(),
                entity.getValidatorConfig(),
                entity.getBaseScore(),
                entity.getValidationBoostScore(),
                entity.getContextBoostScore(),
                entity.getContextKeywords(),
                entity.isBuiltIn(),
                entity.isEnabled(),
                entity.getUpdatedAt()
        );
    }
}
