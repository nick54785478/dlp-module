package com.dlp.config.config;

import com.dlp.application.port.out.NerDetectorPort;
import com.dlp.application.port.out.SemanticReviewerPort;
import com.dlp.config.properties.DlpAiProperties;
import com.dlp.config.properties.DlpNerProperties;
import com.dlp.config.properties.DlpSemanticProperties;
import com.dlp.infrastructure.adapter.NerDetectorAdapter;
import com.dlp.infrastructure.adapter.SemanticReviewerAdapter;
import com.dlp.infrastructure.engine.detection.ner.OnnxNerDetectionEngine;
import com.dlp.infrastructure.engine.detection.ner.model.NerModelSpec;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.dlp.infrastructure.external.semantic.OllamaSemanticReviewClient;
import com.dlp.infrastructure.external.semantic.model.SemanticReviewConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * L2 本地／外部 AI 進階辨識引擎條件式裝配配置（Configuration Layer）。
 * <p>
 * 採「總開關＋子開關」雙重防護機制：
 * <ul>
 *   <li>總旗標 {@code dlp.ai.enabled=false}（預設）時，所有 L2／外部 AI Bean 一律不註冊，
 *       完全不載入 ONNX 原生函式庫、不建立 Ollama HTTP 客戶端，由 {@link DlpOptionalPortConfig}
 *       回退零成本 No-op 適配器。</li>
 *   <li>僅當 {@code dlp.ai.enabled=true} 且對應子開關（{@code dlp.ner.enabled=true} 或
 *       {@code dlp.semantic.enabled=true}）同時啟用時，才註冊對應正式引擎與出站適配器。</li>
 * </ul>
 */
@Configuration
@EnableConfigurationProperties({
        DlpAiProperties.class,
        DlpNerProperties.class,
        DlpSemanticProperties.class
})
public class DlpL2AiConfig {

    private static final Logger log = LoggerFactory.getLogger(DlpL2AiConfig.class);

    private static final String NER_ENABLED_EXPR =
            "'${dlp.ai.enabled:false}' == 'true' and '${dlp.ner.enabled:false}' == 'true'";

    private static final String SEMANTIC_ENABLED_EXPR =
            "'${dlp.ai.enabled:false}' == 'true' and '${dlp.semantic.enabled:false}' == 'true'";

    /**
     * 啟動完成後輸出 L2 外部／本地 AI 雙層開關狀態摘要日誌，便於維運即時確認是否生效。
     *
     * @param aiProperties       AI 總開關屬性
     * @param nerProperties      NER 子開關屬性
     * @param semanticProperties 語意複檢子開關屬性
     * @return 啟動狀態摘要執行器
     */
    @Bean
    public ApplicationRunner dlpL2AiStatusLogger(
            DlpAiProperties aiProperties,
            DlpNerProperties nerProperties,
            DlpSemanticProperties semanticProperties
    ) {
        return args -> {
            boolean masterEnabled = aiProperties.isEnabled();
            boolean nerActive = masterEnabled && nerProperties.isEnabled();
            boolean semanticActive = masterEnabled && semanticProperties.isEnabled();
            log.info(
                    "[DLP-AI] L2 AI status: dlp.ai.enabled={}, nerActive={} (dlp.ner.enabled={}), semanticActive={} (dlp.semantic.enabled={}, model={}, timeoutMs={})",
                    masterEnabled,
                    nerActive,
                    nerProperties.isEnabled(),
                    semanticActive,
                    semanticProperties.isEnabled(),
                    semanticProperties.getModel(),
                    semanticProperties.getTimeoutMs()
            );
        };
    }

    /**
     * 當 {@code dlp.ai.enabled=true} 且 {@code dlp.ner.enabled=true} 時註冊 JVM 內嵌 ONNX NER 偵測引擎 Bean，
     * 並於應用關閉時透過 {@code close()} 釋放原生記憶體資源。
     *
     * @param properties 外部化 L2 NER 屬性配置
     * @return 初始化完成之 ONNX NER 偵測引擎
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnExpression(NER_ENABLED_EXPR)
    public OnnxNerDetectionEngine onnxNerDetectionEngine(DlpNerProperties properties) {
        NerModelSpec config = new NerModelSpec(
                properties.isEnabled(),
                properties.getModelPath(),
                properties.getTokenizerPath(),
                properties.getLabelsPath(),
                properties.getMaxSequenceLength(),
                properties.getChunkStride(),
                properties.getMinConfidence(),
                properties.getIntraOpNumThreads(),
                properties.getMissingModelBehavior(),
                properties.getLabelMapping()
        );
        OnnxNerDetectionEngine engine = new OnnxNerDetectionEngine(config);
        log.info(
                "[DLP-NER] Initialized OnnxNerDetectionEngine: active={}, labels={}, maxSeqLen={}, minConfidence={}, threads={}",
                engine.isActive(),
                engine.labelCount(),
                config.maxSequenceLength(),
                config.minConfidence(),
                config.intraOpNumThreads()
        );
        return engine;
    }

    /**
     * 當 {@code dlp.ai.enabled=true} 且 {@code dlp.ner.enabled=true} 時註冊正式 {@link NerDetectorPort}
     * 出站適配器，覆蓋 {@link DlpOptionalPortConfig#defaultNerDetectorPort()} No-op 預設實作。
     *
     * @param nerDetectionEngine ONNX NER 偵測引擎
     * @param dataMaskingEngine  無金鑰不可逆遮罩引擎
     * @return 正式 L2 NER 出站適配器
     */
    @Bean
    @ConditionalOnExpression(NER_ENABLED_EXPR)
    public NerDetectorPort nerDetectorAdapter(
            OnnxNerDetectionEngine nerDetectionEngine,
            DataMaskingEngine dataMaskingEngine
    ) {
        return new NerDetectorAdapter(nerDetectionEngine, dataMaskingEngine);
    }

    /**
     * 當 {@code dlp.ai.enabled=true} 且 {@code dlp.semantic.enabled=true} 時註冊本地 Ollama 語意複檢客戶端。
     *
     * @param properties 外部化 L2 語意複檢屬性配置
     * @return 初始化完成之 Ollama 語意複檢客戶端
     */
    @Bean
    @ConditionalOnExpression(SEMANTIC_ENABLED_EXPR)
    public OllamaSemanticReviewClient ollamaSemanticReviewClient(DlpSemanticProperties properties) {
        SemanticReviewConfig config = new SemanticReviewConfig(
                properties.isEnabled(),
                properties.getBaseUrl(),
                properties.getModel(),
                properties.getTimeoutMs(),
                properties.getMaxInputChars(),
                properties.getMinConfidence(),
                properties.getTemperature(),
                properties.getFailureStrategy()
        );
        log.info(
                "[DLP-SEMANTIC] Initialized OllamaSemanticReviewClient: baseUrl={}, model={}, timeoutMs={}, minConfidence={}, failureStrategy={}",
                config.baseUrl(),
                config.model(),
                config.timeoutMs(),
                config.minConfidence(),
                config.failureStrategy()
        );
        return new OllamaSemanticReviewClient(config);
    }

    /**
     * 當 {@code dlp.ai.enabled=true} 且 {@code dlp.semantic.enabled=true} 時註冊正式
     * {@link SemanticReviewerPort} 出站適配器，覆蓋 {@link DlpOptionalPortConfig#defaultSemanticReviewerPort()}。
     *
     * @param reviewClient      本地 Ollama 語意複檢客戶端
     * @param dataMaskingEngine 無金鑰不可逆遮罩引擎
     * @return 正式 L2 語意複檢出站適配器
     */
    @Bean
    @ConditionalOnExpression(SEMANTIC_ENABLED_EXPR)
    public SemanticReviewerPort semanticReviewerAdapter(
            OllamaSemanticReviewClient reviewClient,
            DataMaskingEngine dataMaskingEngine
    ) {
        return new SemanticReviewerAdapter(reviewClient, dataMaskingEngine);
    }
}
