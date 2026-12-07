package com.dlp.config.config;

import com.dlp.config.properties.DlpDictionaryProperties;
import com.dlp.config.properties.DlpEdmProperties;
import com.dlp.config.properties.DlpExtractionProperties;

import com.dlp.infrastructure.engine.detection.dictionary.AhoCorasickDictionaryEngine;
import com.dlp.infrastructure.engine.detection.edm.BloomFilterEdmEngine;
import com.dlp.infrastructure.engine.detection.pattern.validator.BuiltInPatternValidatorStrategies;
import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorRegistry;
import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorStrategy;
import com.dlp.infrastructure.engine.extraction.TikaContentExtractionEngine;
import com.dlp.infrastructure.engine.detection.dictionary.model.DictionaryKeywordSpec;
import com.dlp.infrastructure.engine.detection.edm.model.EdmIndexSpec;
import com.dlp.infrastructure.engine.extraction.model.ExtractionSecurityLimits;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * DLP 本機核心技術引擎組裝配置（Configuration Layer）。
 * <p>
 * 負責將外部化屬性（{@link DlpDictionaryProperties}、{@link DlpExtractionProperties}）轉換並注入至
 * 純 Java 引擎元件（{@link AhoCorasickDictionaryEngine}、{@link TikaContentExtractionEngine}），
 * 保持 {@code infrastructure/engine} 套件不直接耦合 Spring 配置註解。
 */
@Configuration
@EnableConfigurationProperties({
        DlpDictionaryProperties.class,
        DlpExtractionProperties.class,
        DlpEdmProperties.class
})
public class DlpEngineConfig {

    private static final Logger log = LoggerFactory.getLogger(DlpEngineConfig.class);

    /**
     * 註冊 Aho-Corasick 敏感詞典偵測引擎 Bean。
     *
     * @param properties 外部化詞典關鍵字與權重設定
     * @return 預編譯完成的敏感詞典引擎
     */
    @Bean
    public AhoCorasickDictionaryEngine ahoCorasickDictionaryEngine(DlpDictionaryProperties properties) {
        List<DictionaryKeywordSpec> specs = new ArrayList<>();
        for (String keyword : properties.getKeywords()) {
            if (keyword != null && !keyword.isBlank()) {
                specs.add(new DictionaryKeywordSpec(keyword, properties.getDefaultScore()));
            }
        }
        for (Map.Entry<String, Double> entry : properties.getWeightedKeywords().entrySet()) {
            if (entry.getKey() != null && !entry.getKey().isBlank() && entry.getValue() != null) {
                specs.add(new DictionaryKeywordSpec(entry.getKey(), entry.getValue()));
            }
        }
        return new AhoCorasickDictionaryEngine(
                properties.isEnabled(),
                properties.getDefaultScore(),
                specs
        );
    }

    /**
     * 註冊 Apache Tika 內容擷取與 ZIP Bomb 防護引擎 Bean。
     *
     * @param properties 外部化檔案大小與壓縮檔安全上限設定
     * @return 檔案內容擷取引擎
     */
    @Bean
    public TikaContentExtractionEngine tikaContentExtractionEngine(DlpExtractionProperties properties) {
        ExtractionSecurityLimits limits = new ExtractionSecurityLimits(
                properties.getMaxFileSizeBytes(),
                properties.getMaxExtractedChars(),
                properties.getMaxArchiveDepth(),
                properties.getMaxArchiveEntries(),
                properties.getMaxUncompressedArchiveBytes(),
                properties.getMaxCompressionRatio(),
                properties.getMinBytesForRatioCheck()
        );
        return new TikaContentExtractionEngine(limits);
    }

    /**
     * 註冊 Guava BloomFilter 企業精準名單比對（EDM）引擎 Bean。
     *
     * @param properties 外部化 EDM 鹽值、誤判率與指紋來源設定
     * @return 初始化完成之零明文 EDM 偵測引擎
     */
    @Bean
    public BloomFilterEdmEngine bloomFilterEdmEngine(DlpEdmProperties properties) {
        EdmIndexSpec config = new EdmIndexSpec(
                properties.isEnabled(),
                properties.getSalt(),
                properties.getExpectedInsertions(),
                properties.getFpp(),
                properties.isExactConfirmationEnabled(),
                properties.getMatchScore(),
                properties.getMinTokenLength(),
                properties.isStripSeparators(),
                properties.isEnableCjkNgram(),
                properties.getCjkMinLen(),
                properties.getCjkMaxLen()
        );
        // 啟動期組裝引擎：僅接受 64 碼預先雜湊指紋（嚴守零明文組態）；啟動後將由 DlpDefaultEdmInitializer 自 DB 同步全量啟用指紋
        BloomFilterEdmEngine engine = new BloomFilterEdmEngine(
                config,
                properties.getPrehashedFingerprints(),
                List.of()
        );
        // 啟動狀態檢核日誌：僅輸出載入筆數與開關摘要（嚴禁記錄 salt 或任何敏感內容）
        log.info(
                "[DLP-EDM] Initialized BloomFilterEdmEngine: enabled={}, indexedRecords={}, exactConfirmation={}, cjkNgram={}",
                config.enabled(),
                engine.indexedRecordCount(),
                config.exactConfirmationEnabled(),
                config.enableCjkNgram()
        );
        // 空名單提示：若啟動配置尚未預載指紋，仍可於啟動後透過 DB（/api/v1/dlp/edm-fingerprints）動態寫入並熱重載
        if (config.enabled() && engine.indexedRecordCount() == 0) {
            log.info("[DLP-EDM] EDM engine initialized with 0 startup fingerprints; awaiting DB reload or API registration at /api/v1/dlp/edm-fingerprints.");
        }
        return engine;
    }

    /**
     * 註冊開放式 L1 正則規則驗證器註冊表 Bean。
     * <p>
     * 自動合併系統內建 10 組策略（含 {@code WEIGHTED_MODULO}、{@code MOD97_IBAN}、{@code CIDR_MATCH}、
     * {@code SHANNON_ENTROPY}、{@code LUHN} 等）與宿主專案透過 Spring DI 註冊之任意外掛
     * {@link PatternValidatorStrategy} Bean（同代碼以外掛優先覆蓋，完全符合 OCP 開閉原則）。
     *
     * @param customStrategies 宿主專案或外掛模組額外註冊之驗證器策略清單（可為空）
     * @return 初始化完成之開放式驗證器註冊表
     */
    @Bean
    public PatternValidatorRegistry patternValidatorRegistry(List<PatternValidatorStrategy> customStrategies) {
        List<PatternValidatorStrategy> merged = new ArrayList<>(BuiltInPatternValidatorStrategies.all());
        if (customStrategies != null && !customStrategies.isEmpty()) {
            merged.addAll(customStrategies);
        }
        PatternValidatorRegistry registry = new PatternValidatorRegistry(merged);
        log.info(
                "[DLP-PATTERN] Initialized PatternValidatorRegistry: registeredValidators={} (customPlugins={})",
                registry.listStrategies().size(),
                customStrategies == null ? 0 : customStrategies.size()
        );
        return registry;
    }
}
