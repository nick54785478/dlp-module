package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.PatternRuleReloaderPort;
import com.dlp.application.shared.dto.PatternRuleGottenResult;
import com.dlp.application.shared.dto.PatternValidatorGottenResult;
import com.dlp.infrastructure.engine.detection.pattern.Re2jPatternDetectionEngine;
import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorRegistry;
import com.dlp.infrastructure.engine.detection.pattern.model.PatternRuleSpec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * L1 正則偵測引擎預檢、開放式驗證器探索與無鎖熱重載出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link PatternRuleReloaderPort}，協調由 Spring DI 組裝之 {@link PatternValidatorRegistry}
 * 與 {@link Re2jPatternDetectionEngine}，完成寫入前雙重預檢（RE2/J 語法＋動態驗證器參數）與原子快照切換。
 */
@Component
public class PatternRuleReloaderAdapter implements PatternRuleReloaderPort {

    private static final Logger log = LoggerFactory.getLogger(PatternRuleReloaderAdapter.class);

    private final Re2jPatternDetectionEngine patternDetectionEngine;
    private final PatternValidatorRegistry patternValidatorRegistry;

    /**
     * 建立正則規則熱重載適配器。
     *
     * @param patternDetectionEngine   底層 RE2/J 正則偵測引擎
     * @param patternValidatorRegistry 開放式驗證器策略註冊表
     */
    public PatternRuleReloaderAdapter(
            Re2jPatternDetectionEngine patternDetectionEngine,
            PatternValidatorRegistry patternValidatorRegistry
    ) {
        this.patternDetectionEngine = Objects.requireNonNull(
                patternDetectionEngine, "patternDetectionEngine must not be null");
        this.patternValidatorRegistry = Objects.requireNonNull(
                patternValidatorRegistry, "patternValidatorRegistry must not be null");
    }

    /**
     * 同時預檢 RE2/J 正則語法、驗證器代碼是否存在及 {@code validatorConfig} 參數合法性。
     *
     * @param regexPattern    待預檢之正則表達式
     * @param validatorType   開放式驗證器代碼
     * @param validatorConfig 驗證器參數設定映射
     * @throws IllegalArgumentException 當正則語法非法、驗證器不存在或參數格式錯誤時拋出
     */
    @Override
    public void validateRuleDefinition(
            String regexPattern,
            String validatorType,
            Map<String, Object> validatorConfig
    ) {
        Re2jPatternDetectionEngine.validateRegex(regexPattern);
        patternValidatorRegistry.validate(validatorType, validatorConfig);
    }

    /**
     * 將最新啟用中之正則規則全量預編譯為 {@link PatternRuleSpec} 並原子熱切換至線上引擎快照。
     *
     * @param enabledRules 最新所有啟用中的正則規則 DTO 清單
     */
    @Override
    public void reload(List<PatternRuleGottenResult> enabledRules) {
        Objects.requireNonNull(enabledRules, "enabledRules must not be null");
        List<PatternRuleSpec> compiledSpecs = new ArrayList<>(enabledRules.size());
        for (PatternRuleGottenResult rule : enabledRules) {
            compiledSpecs.add(new PatternRuleSpec(
                    rule.ruleCode(),
                    rule.sensitivityType(),
                    Re2jPatternDetectionEngine.compileRegex(rule.regexPattern()),
                    patternValidatorRegistry.resolve(rule.validatorType(), rule.validatorConfig()),
                    rule.baseScore(),
                    rule.validationBoostScore(),
                    rule.contextBoostScore(),
                    rule.contextKeywords()
            ));
        }
        patternDetectionEngine.reload(compiledSpecs);
        log.info("[DLP-PATTERN] Reloaded Re2jPatternDetectionEngine snapshot: activeRules={}", compiledSpecs.size());
    }

    /**
     * 動態回傳目前註冊表中所有可用的驗證器描述資訊（含系統內建與宿主外掛策略）。
     *
     * @return 可用驗證器 DTO 清單
     */
    @Override
    public List<PatternValidatorGottenResult> listAvailableValidators() {
        return patternValidatorRegistry.listStrategies().stream()
                .map(s -> new PatternValidatorGottenResult(
                        s.code(),
                        s.description(),
                        s.configSchema()
                ))
                .toList();
    }
}
