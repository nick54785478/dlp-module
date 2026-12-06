package com.dlp.config.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.dlp.application.port.out.NerDetectorPort;
import com.dlp.application.port.out.SemanticReviewerPort;
import com.dlp.config.properties.DlpAiProperties;
import com.dlp.config.properties.DlpSemanticProperties;
import com.dlp.infrastructure.adapter.NerDetectorAdapter;
import com.dlp.infrastructure.adapter.SemanticReviewerAdapter;
import com.dlp.infrastructure.engine.detection.ner.OnnxNerDetectionEngine;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.dlp.infrastructure.external.semantic.OllamaSemanticReviewClient;
import com.dlp.infrastructure.external.semantic.model.SemanticReviewConfig.FailureStrategy;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * L2 外部／本地 AI 總開關（{@code dlp.ai.enabled}）與子開關條件式裝配測試（P4-14 / P4-15）。
 * <p>
 * 驗證當總旗標 {@code dlp.ai.enabled=false} 時，即使子開關為 {@code true} 亦強制不註冊任何 AI Bean；
 * 僅當總開關與對應子開關同時為 {@code true} 時才裝配正式適配器。
 */
@SpringBootTest
class DlpL2AiMasterFlagTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withBean(DataMaskingEngine.class)
            .withUserConfiguration(DlpL2AiConfig.class, DlpOptionalPortConfig.class);

    @Autowired
    private DlpAiProperties dlpAiProperties;

    @Autowired
    private DlpSemanticProperties dlpSemanticProperties;

    @Autowired
    private SemanticReviewerPort semanticReviewerPort;

    /**
     * Feature: 預設 application.yml 關閉外部 AI 總開關與語意複檢
     * Scenario: 未開啟 dlp.ai.enabled 時應正確綁定預設屬性並回退 No-op 語意複檢埠
     *   Given 系統以預設 application.yml（dlp.ai.enabled=false、dlp.semantic.enabled=false）啟動
     *   When 檢查 DlpAiProperties、DlpSemanticProperties 與呼叫 SemanticReviewerPort
     *   Then 總開關與子開關皆為 false，SemanticReviewerPort 回傳空清單不連線 Ollama
     */
    @Test
    void shouldDefaultMasterAiFlagToFalseAndUseNoopSemanticPort() {
        assertThat(dlpAiProperties.isEnabled()).isFalse();
        assertThat(dlpSemanticProperties.isEnabled()).isFalse();
        assertThat(dlpSemanticProperties.getModel()).isEqualTo("qwen2.5:3b");
        assertThat(dlpSemanticProperties.getFailureStrategy()).isEqualTo(FailureStrategy.DEGRADE_SKIP);
        assertThat(semanticReviewerPort).isNotInstanceOf(SemanticReviewerAdapter.class);
        assertThat(semanticReviewerPort.review("測試合約機密條款", List.of())).isEmpty();
    }

    /**
     * Feature: AI 總開關一鍵封鎖所有外部／L2 AI 元件
     * Scenario: 當 dlp.ai.enabled=false 但子開關 dlp.ner.enabled=true 且 dlp.semantic.enabled=true 時，仍不得註冊任何 AI Bean
     *   Given dlp.ai.enabled=false 且 dlp.ner.enabled=true 與 dlp.semantic.enabled=true
     *   When 啟動 Spring 條件式配置上下文
     *   Then OnnxNerDetectionEngine 與 OllamaSemanticReviewClient 皆不存在，兩埠皆維持 No-op 實作
     */
    @Test
    void shouldBlockAllAiBeansWhenMasterFlagIsFalseEvenIfChildFlagsAreTrue() {
        contextRunner
                .withPropertyValues(
                        "dlp.ai.enabled=false",
                        "dlp.ner.enabled=true",
                        "dlp.semantic.enabled=true"
                )
                .run(context -> {
                    assertThat(context).doesNotHaveBean(OnnxNerDetectionEngine.class);
                    assertThat(context).doesNotHaveBean(OllamaSemanticReviewClient.class);
                    assertThat(context.getBean(NerDetectorPort.class)).isNotInstanceOf(NerDetectorAdapter.class);
                    assertThat(context.getBean(SemanticReviewerPort.class)).isNotInstanceOf(SemanticReviewerAdapter.class);
                });
    }

    /**
     * Feature: AI 總開關開啟後依子開關獨立啟用 Ollama 語意複檢或 ONNX NER
     * Scenario: 開啟 dlp.ai.enabled=true 且僅啟用 dlp.semantic.enabled=true 時，只裝配語意複檢適配器
     *   Given dlp.ai.enabled=true、dlp.semantic.enabled=true、dlp.ner.enabled=false
     *   When 啟動 Spring 條件式配置上下文
     *   Then 僅註冊 OllamaSemanticReviewClient 與 SemanticReviewerAdapter，不載入 ONNX NER 引擎
     */
    @Test
    void shouldRegisterOnlySemanticBeansWhenMasterAndSemanticFlagsAreTrue() {
        contextRunner
                .withPropertyValues(
                        "dlp.ai.enabled=true",
                        "dlp.ner.enabled=false",
                        "dlp.semantic.enabled=true",
                        "dlp.semantic.base-url=http://localhost:11434",
                        "dlp.semantic.model=qwen2.5:3b"
                )
                .run(context -> {
                    assertThat(context).doesNotHaveBean(OnnxNerDetectionEngine.class);
                    assertThat(context).hasSingleBean(OllamaSemanticReviewClient.class);
                    assertThat(context.getBean(SemanticReviewerPort.class))
                            .isInstanceOf(SemanticReviewerAdapter.class);
                    assertThat(context.getBean(NerDetectorPort.class))
                            .isNotInstanceOf(NerDetectorAdapter.class);
                });
    }

    /**
     * Feature: 條件式裝配不受 Configuration 掃描順序影響（消除 @ConditionalOnMissingBean 競態）
     * Scenario: 即使 DlpOptionalPortConfig 先於 DlpL2AiConfig 載入，開啟雙層開關時仍須正確裝配正式適配器
     *   Given 反轉註冊順序（DlpOptionalPortConfig 在前、DlpL2AiConfig 在後）且 dlp.ai.enabled=true、dlp.semantic.enabled=true
     *   When 啟動 Spring 條件式配置上下文
     *   Then SemanticReviewerPort 必須是 SemanticReviewerAdapter，絕不被 No-op 搶先覆蓋
     */
    @Test
    void shouldAlwaysWireSemanticAdapterRegardlessOfConfigurationScanOrder() {
        new ApplicationContextRunner()
                .withBean(DataMaskingEngine.class)
                .withUserConfiguration(DlpOptionalPortConfig.class, DlpL2AiConfig.class)
                .withPropertyValues(
                        "dlp.ai.enabled=true",
                        "dlp.ner.enabled=false",
                        "dlp.semantic.enabled=true"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(OllamaSemanticReviewClient.class);
                    assertThat(context.getBean(SemanticReviewerPort.class))
                            .isInstanceOf(SemanticReviewerAdapter.class);
                });
    }
}
