package com.dlp.config.config;

import com.dlp.application.port.out.DictionaryDetectorPort;
import com.dlp.application.port.out.ExactDataMatcherPort;
import com.dlp.application.port.out.ExternalDataProtectorPort;
import com.dlp.application.port.out.NerDetectorPort;
import com.dlp.application.port.out.SemanticReviewerPort;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 選配出站埠預設 No-op 適配器配置（Configuration Layer）。
 * <p>
 * 依據漸進演進原則，為 P1～P3 階段之選配出站埠（敏感詞典、EDM 精準名單、本地 NER、
 * 本地語意複檢與外部 KMS 委派）註冊 {@link ConditionalOnMissingBean} 預設實作，
 * 使模組在純 L1 或未啟用 AI／外部 KMS 的環境下仍可零阻礙啟動；當後續階段實作真實適配器時，
 * Spring 將自動以正式 Bean 取代對應預設實作。
 */
@Configuration
public class DlpOptionalPortConfig {

    /**
     * 預設敏感詞典偵測 No-op 適配器（預設由 {@code DictionaryDetectorAdapter} 正式覆蓋，僅於未啟用時回退）。
     *
     * @return 回傳空清單之預設詞典偵測埠
     */
    @Bean
    @ConditionalOnMissingBean(DictionaryDetectorPort.class)
    public DictionaryDetectorPort defaultDictionaryDetectorPort() {
        return content -> List.of();
    }

    /**
     * 預設企業精準名單比對 No-op 適配器（預設由 {@code ExactDataMatcherAdapter} 正式覆蓋，僅於未啟用時回退）。
     *
     * @return 回傳空清單之預設精準名單比對埠
     */
    @Bean
    @ConditionalOnMissingBean(ExactDataMatcherPort.class)
    public ExactDataMatcherPort defaultExactDataMatcherPort() {
        return content -> List.of();
    }

    /**
     * 預設本地 NER 偵測 No-op 適配器（須同時設定 {@code dlp.ai.enabled=true} 與 {@code dlp.ner.enabled=true}
     * 才由 {@code DlpL2AiConfig} 註冊之 {@code NerDetectorAdapter} 接手；採互斥條件確保不受掃描順序影響）。
     *
     * @return 回傳空清單之預設 NER 偵測埠
     */
    @Bean
    @ConditionalOnExpression("not ('${dlp.ai.enabled:false}' == 'true' and '${dlp.ner.enabled:false}' == 'true')")
    @ConditionalOnMissingBean(NerDetectorPort.class)
    public NerDetectorPort defaultNerDetectorPort() {
        return (content, enabledTypes) -> List.of();
    }

    /**
     * 預設本地語意複檢 No-op 適配器（須同時設定 {@code dlp.ai.enabled=true} 與 {@code dlp.semantic.enabled=true}
     * 才由 {@code DlpL2AiConfig} 註冊之 {@code SemanticReviewerAdapter} 接手；採互斥條件確保不受掃描順序影響）。
     *
     * @return 回傳空清單之預設語意複檢埠
     */
    @Bean
    @ConditionalOnExpression("not ('${dlp.ai.enabled:false}' == 'true' and '${dlp.semantic.enabled:false}' == 'true')")
    @ConditionalOnMissingBean(SemanticReviewerPort.class)
    public SemanticReviewerPort defaultSemanticReviewerPort() {
        return (content, preliminaryFindings) -> List.of();
    }

    /**
     * 預設外部 KMS／加密委派 Fail-Closed 適配器（待 P2-10 外部 KMS 適配器覆蓋）。
     * <p>
     * 採安全預設（Fail-Closed）：若策略要求 {@code DELEGATE_ENCRYPT} 但尚未配置外部加密服務，
     * 直接拋出異常拒絕靜默放行明文。
     *
     * @return Fail-Closed 預設外部可逆保護埠
     */
    @Bean
    @ConditionalOnMissingBean(ExternalDataProtectorPort.class)
    public ExternalDataProtectorPort defaultExternalDataProtectorPort() {
        return (originalContent, findings, traceId) -> {
            throw new UnsupportedOperationException(
                    "ExternalDataProtectorPort adapter is not configured for DELEGATE_ENCRYPT action");
        };
    }
}
