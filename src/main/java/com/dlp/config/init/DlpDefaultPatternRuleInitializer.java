package com.dlp.config.init;

import com.dlp.application.port.out.PatternRuleReloaderPort;
import com.dlp.application.port.out.PatternRuleRepositoryPort;
import com.dlp.infrastructure.engine.detection.pattern.catalog.BuiltInPatternRuleCatalog;
import com.dlp.infrastructure.engine.detection.pattern.catalog.BuiltInPatternRuleCatalog.BuiltInRuleDefinition;
import com.dlp.infrastructure.persistence.patternrule.entity.PatternRuleEntity;
import com.dlp.infrastructure.persistence.patternrule.repository.PatternRuleJpaRepository;
import java.time.Instant;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 預設 L1 正則偵測規則啟動初始化與熱載入器（Configuration Layer - Init）。
 * <p>
 * 於應用啟動時執行兩項任務：
 * <ol>
 *   <li>以冪等方式將 {@link BuiltInPatternRuleCatalog} 內建的 12 條台灣個資與雲端憑證規則寫入
 *       {@code dlp_pattern_rule}（標記 {@code builtIn = true}）；若維運人員曾修改既有內建規則，
 *       啟動時不會覆寫其客製設定。</li>
 *   <li>從資料庫載入所有啟用中的規則（包含維運人員自訂的跨國／多雲規則），透過
 *       {@link PatternRuleReloaderPort#reload(java.util.List)} 同步刷新記憶體規則快照。</li>
 * </ol>
 */
@Component
@Order(15)
public class DlpDefaultPatternRuleInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DlpDefaultPatternRuleInitializer.class);

    private final PatternRuleJpaRepository patternRuleJpaRepository;
    private final PatternRuleRepositoryPort patternRuleRepositoryPort;
    private final PatternRuleReloaderPort patternRuleReloaderPort;

    /**
     * 建立預設正則偵測規則初始化器。
     *
     * @param patternRuleJpaRepository  正則規則 JPA 儲存庫
     * @param patternRuleRepositoryPort 正則規則持久化出站埠
     * @param patternRuleReloaderPort   正則引擎熱重載出站埠
     */
    public DlpDefaultPatternRuleInitializer(
            PatternRuleJpaRepository patternRuleJpaRepository,
            PatternRuleRepositoryPort patternRuleRepositoryPort,
            PatternRuleReloaderPort patternRuleReloaderPort
    ) {
        this.patternRuleJpaRepository = Objects.requireNonNull(
                patternRuleJpaRepository, "patternRuleJpaRepository must not be null");
        this.patternRuleRepositoryPort = Objects.requireNonNull(
                patternRuleRepositoryPort, "patternRuleRepositoryPort must not be null");
        this.patternRuleReloaderPort = Objects.requireNonNull(
                patternRuleReloaderPort, "patternRuleReloaderPort must not be null");
    }

    /**
     * 啟動時冪等預載 12 條內建預設規則並將資料庫中所有啟用規則熱載入至記憶體引擎快照。
     *
     * @param args 應用啟動參數
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Instant now = Instant.now();
        int seeded = 0;
        for (BuiltInRuleDefinition def : BuiltInPatternRuleCatalog.defaults()) {
            if (patternRuleJpaRepository.existsById(def.ruleId())
                    || patternRuleJpaRepository.existsByRuleCode(def.ruleCode())) {
                continue;
            }
            PatternRuleEntity entity = PatternRuleEntity.create(
                    def.ruleId(),
                    def.ruleCode(),
                    def.region(),
                    def.category(),
                    def.sensitivityType().name(),
                    def.regexPattern(),
                    def.validatorType(),
                    def.validatorConfig(),
                    def.baseScore(),
                    def.validationBoostScore(),
                    def.contextBoostScore(),
                    def.contextKeywords(),
                    true,
                    true,
                    now
            );
            patternRuleJpaRepository.saveAndFlush(entity);
            seeded++;
        }
        var activeRules = patternRuleRepositoryPort.findAllEnabled();
        patternRuleReloaderPort.reload(activeRules);
        log.info("[DLP-PATTERN] Default pattern rule initialization completed: newlySeeded={}, activeLoaded={}",
                seeded, activeRules.size());
    }
}
