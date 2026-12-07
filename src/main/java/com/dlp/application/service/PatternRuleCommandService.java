package com.dlp.application.service;

import com.dlp.application.assembler.PatternRuleDtoAssembler;
import com.dlp.application.port.in.CreatePatternRuleUseCase;
import com.dlp.application.port.in.UpdatePatternRuleUseCase;
import com.dlp.application.port.out.PatternRuleReloaderPort;
import com.dlp.application.port.out.PatternRuleRepositoryPort;
import com.dlp.application.shared.command.CreatePatternRuleCommand;
import com.dlp.application.shared.command.SavePatternRuleCommand;
import com.dlp.application.shared.command.UpdatePatternRuleCommand;
import com.dlp.application.shared.dto.PatternRuleCreatedResult;
import com.dlp.application.shared.dto.PatternRuleGottenResult;
import com.dlp.application.shared.dto.PatternRuleUpdatedResult;
import com.dlp.application.shared.exception.DuplicatePatternRuleCodeException;
import com.dlp.application.shared.exception.PatternRuleNotFoundException;
import com.dlp.application.shared.vo.RuleId;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * L1 正則偵測規則寫入端應用服務（CQRS CommandService）。
 * <p>
 * 實作 {@link CreatePatternRuleUseCase} 與 {@link UpdatePatternRuleUseCase}：
 * <ol>
 *   <li>寫入前驗證欄位完整性、三段分數範圍、Google RE2/J 正則語法、開放式驗證器代碼存在性與
 *       {@code validatorConfig} 規格合法性。</li>
 *   <li>透過 {@link PatternRuleRepositoryPort} 完成持久化。</li>
 *   <li>異動完成後即時呼叫 {@link PatternRuleReloaderPort#reload(List)} 原子熱切換線上掃描快照。</li>
 * </ol>
 */
@Service
@Transactional
public class PatternRuleCommandService implements CreatePatternRuleUseCase, UpdatePatternRuleUseCase {

    private final PatternRuleRepositoryPort patternRuleRepositoryPort;
    private final PatternRuleReloaderPort patternRuleReloaderPort;
    private final PatternRuleDtoAssembler patternRuleDtoAssembler;

    /**
     * 建立正則偵測規則寫入端服務。
     *
     * @param patternRuleRepositoryPort 正則規則持久化出站埠
     * @param patternRuleReloaderPort   正則引擎預檢與熱重載出站埠
     * @param patternRuleDtoAssembler   正則規則應用層資料組裝器
     */
    public PatternRuleCommandService(
            PatternRuleRepositoryPort patternRuleRepositoryPort,
            PatternRuleReloaderPort patternRuleReloaderPort,
            PatternRuleDtoAssembler patternRuleDtoAssembler
    ) {
        this.patternRuleRepositoryPort = Objects.requireNonNull(
                patternRuleRepositoryPort, "patternRuleRepositoryPort must not be null");
        this.patternRuleReloaderPort = Objects.requireNonNull(
                patternRuleReloaderPort, "patternRuleReloaderPort must not be null");
        this.patternRuleDtoAssembler = Objects.requireNonNull(
                patternRuleDtoAssembler, "patternRuleDtoAssembler must not be null");
    }

    /**
     * 建立新的自訂 L1 正則偵測規則並即時觸發引擎熱重載。
     *
     * @param command 建立正則規則命令物件
     * @return 建立完成之正則規則結果 DTO
     * @throws IllegalArgumentException          當參數、RE2/J 語法、驗證器代碼或動態設定不合法時拋出
     * @throws DuplicatePatternRuleCodeException 當業務規則代碼已存在時拋出
     */
    @Override
    public PatternRuleCreatedResult execute(CreatePatternRuleCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        String normalizedCode = requireNonBlank(command.ruleCode(), "ruleCode").toUpperCase(Locale.ROOT);
        String normalizedRegion = requireNonBlank(command.region(), "region").toUpperCase(Locale.ROOT);
        String normalizedCategory = requireNonBlank(command.category(), "category").toUpperCase(Locale.ROOT);
        Objects.requireNonNull(command.sensitivityType(), "sensitivityType must not be null");
        String regexPattern = requireNonBlank(command.regexPattern(), "regexPattern");
        String normalizedValidator = requireNonBlank(command.validatorType(), "validatorType").toUpperCase(Locale.ROOT);
        Map<String, Object> safeConfig = copyConfig(command.validatorConfig());

        validateScores(command.baseScore(), command.validationBoostScore(), command.contextBoostScore());
        // 寫入前強制驗證 RE2/J 正則語法、驗證器是否已註冊且 validatorConfig 通過該策略檢核
        patternRuleReloaderPort.validateRuleDefinition(regexPattern, normalizedValidator, safeConfig);

        if (patternRuleRepositoryPort.existsByRuleCode(normalizedCode)) {
            throw new DuplicatePatternRuleCodeException(normalizedCode);
        }

        SavePatternRuleCommand toSave = new SavePatternRuleCommand(
                new RuleId("pattern-" + UUID.randomUUID()),
                normalizedCode,
                normalizedRegion,
                normalizedCategory,
                command.sensitivityType(),
                regexPattern,
                normalizedValidator,
                safeConfig,
                command.baseScore(),
                command.validationBoostScore(),
                command.contextBoostScore(),
                sanitizeKeywords(command.contextKeywords()),
                false,
                command.enabled(),
                Instant.now()
        );
        patternRuleRepositoryPort.save(toSave);
        patternRuleReloaderPort.reload(patternRuleRepositoryPort.findAllEnabled());
        return patternRuleDtoAssembler.toCreatedResult(toSave);
    }

    /**
     * 更新既有 L1 正則偵測規則並即時觸發引擎熱重載。
     *
     * @param command 更新正則規則命令物件
     * @return 更新完成之正則規則結果 DTO
     * @throws PatternRuleNotFoundException 當查無目標規則識別碼時拋出
     * @throws IllegalArgumentException     當參數、RE2/J 語法或驗證器設定不合法時拋出
     */
    @Override
    public PatternRuleUpdatedResult execute(UpdatePatternRuleCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(command.ruleId(), "ruleId must not be null");
        String normalizedRegion = requireNonBlank(command.region(), "region").toUpperCase(Locale.ROOT);
        String normalizedCategory = requireNonBlank(command.category(), "category").toUpperCase(Locale.ROOT);
        Objects.requireNonNull(command.sensitivityType(), "sensitivityType must not be null");
        String regexPattern = requireNonBlank(command.regexPattern(), "regexPattern");
        String normalizedValidator = requireNonBlank(command.validatorType(), "validatorType").toUpperCase(Locale.ROOT);
        Map<String, Object> safeConfig = copyConfig(command.validatorConfig());

        validateScores(command.baseScore(), command.validationBoostScore(), command.contextBoostScore());
        patternRuleReloaderPort.validateRuleDefinition(regexPattern, normalizedValidator, safeConfig);

        PatternRuleGottenResult existing = patternRuleRepositoryPort.findById(command.ruleId())
                .orElseThrow(() -> new PatternRuleNotFoundException(
                        "Pattern rule not found: " + command.ruleId().value()));

        SavePatternRuleCommand toUpdate = new SavePatternRuleCommand(
                existing.ruleId(),
                existing.ruleCode(),
                normalizedRegion,
                normalizedCategory,
                command.sensitivityType(),
                regexPattern,
                normalizedValidator,
                safeConfig,
                command.baseScore(),
                command.validationBoostScore(),
                command.contextBoostScore(),
                sanitizeKeywords(command.contextKeywords()),
                existing.builtIn(),
                command.enabled(),
                Instant.now()
        );
        patternRuleRepositoryPort.save(toUpdate);
        patternRuleReloaderPort.reload(patternRuleRepositoryPort.findAllEnabled());
        return patternRuleDtoAssembler.toUpdatedResult(toUpdate);
    }

    private static void validateScores(double baseScore, double validationBoostScore, double contextBoostScore) {
        validateUnitScore(baseScore, "baseScore");
        validateUnitScore(validationBoostScore, "validationBoostScore");
        validateUnitScore(contextBoostScore, "contextBoostScore");
    }

    private static void validateUnitScore(double score, String fieldName) {
        if (Double.isNaN(score) || score < 0.0 || score > 1.0) {
            throw new IllegalArgumentException(fieldName + " must be between 0.0 and 1.0");
        }
    }

    private static Map<String, Object> copyConfig(Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return Map.of();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(config));
    }

    private static List<String> sanitizeKeywords(List<String> keywords) {
        if (keywords == null || keywords.isEmpty()) {
            return List.of();
        }
        return keywords.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
        return value.trim();
    }
}
