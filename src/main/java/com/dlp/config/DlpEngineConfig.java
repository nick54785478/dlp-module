package com.dlp.config;

import com.dlp.infrastructure.engine.detection.dictionary.AhoCorasickDictionaryEngine;
import com.dlp.infrastructure.engine.detection.dictionary.DictionaryKeywordSpec;
import com.dlp.infrastructure.engine.extraction.ExtractionSecurityLimits;
import com.dlp.infrastructure.engine.extraction.TikaContentExtractionEngine;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
@EnableConfigurationProperties({DlpDictionaryProperties.class, DlpExtractionProperties.class})
public class DlpEngineConfig {

    /**
     * 註冊 Aho-Corasick 敏感詞典偵測引擎 Bean。
     *
     * @param properties        外部化詞典關鍵字與權重設定
     * @param dataMaskingEngine 無金鑰去敏遮罩引擎
     * @return 預編譯完成的敏感詞典引擎
     */
    @Bean
    public AhoCorasickDictionaryEngine ahoCorasickDictionaryEngine(
            DlpDictionaryProperties properties,
            DataMaskingEngine dataMaskingEngine
    ) {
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
                specs,
                dataMaskingEngine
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
}
