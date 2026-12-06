package com.dlp.infrastructure.engine.detection.ner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.port.out.NerDetectorPort;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.config.properties.DlpNerProperties;
import com.dlp.infrastructure.adapter.NerDetectorAdapter;
import com.dlp.infrastructure.engine.detection.ner.model.NerModelSpec;
import com.dlp.infrastructure.engine.detection.ner.model.NerModelSpec.MissingModelBehavior;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * {@link OnnxNerDetectionEngine}、{@link NerDetectorAdapter} 與 {@link DlpNerProperties} 整合與降級測試（P4-14）。
 * <p>
 * 驗證預設關閉零原生載入、找不到模型檔時的 {@code FALLBACK_NOOP} 與 {@code FAIL_FAST} 行為、
 * 適配層零明文遮罩證據組裝，以及 Spring Boot 屬性綁定與 No-op 預設回退。
 */
@SpringBootTest
class OnnxNerDetectionEngineTests {

    @Autowired
    private DlpNerProperties dlpNerProperties;

    @Autowired
    private NerDetectorPort nerDetectorPort;

    /**
     * Feature: 預設純 L1 環境下 L2 NER 零負擔關閉與 No-op 掛載
     * Scenario: 未開啟 dlp.ner.enabled 時應正確綁定預設屬性並回退 No-op 偵測埠
     *   Given 系統以預設 application.yml（dlp.ner.enabled=false）啟動
     *   When 檢查 DlpNerProperties 與呼叫注入之 NerDetectorPort
     *   Then 預設屬性符合規格且 NerDetectorPort 安全回傳空清單不載入 ONNX 原生資源
     */
    @Test
    void shouldBindDefaultPropertiesDisabledAndFallbackToNoopPort() {
        assertThat(dlpNerProperties.isEnabled()).isFalse();
        assertThat(dlpNerProperties.getMaxSequenceLength()).isEqualTo(512);
        assertThat(dlpNerProperties.getChunkStride()).isEqualTo(64);
        assertThat(dlpNerProperties.getMinConfidence()).isEqualTo(0.70);
        assertThat(dlpNerProperties.getMissingModelBehavior()).isEqualTo(MissingModelBehavior.FALLBACK_NOOP);
        assertThat(dlpNerProperties.getLabelMapping())
                .containsEntry("PER", SensitivityType.PERSON_NAME)
                .containsEntry("LOC", SensitivityType.ADDRESS)
                .containsEntry("ORG", SensitivityType.ORGANIZATION);

        List<DetectionFindingGottenResult> findings = nerDetectorPort.detect(
                "聯絡人陳大文住台北市信義區",
                EnumSet.of(SensitivityType.PERSON_NAME, SensitivityType.ADDRESS)
        );
        assertThat(findings).isEmpty();
    }

    /**
     * Feature: 本地模型檔缺失時的降級策略（FALLBACK_NOOP vs FAIL_FAST）
     * Scenario: 模型檔不存在時 FALLBACK_NOOP 應安全降級不中斷啟動，FAIL_FAST 應立即拋出例外
     *   Given 指向不存在 .onnx 模型檔的兩組 NerModelSpec
     *   When 分別以 FALLBACK_NOOP 與 FAIL_FAST 建立 OnnxNerDetectionEngine
     *   Then FALLBACK_NOOP 進入非啟用狀態並回傳空結果，FAIL_FAST 則拋出 IllegalStateException
     */
    @Test
    void shouldHonorMissingModelBehaviorForFallbackNoopAndFailFast() {
        NerModelSpec fallbackConfig = new NerModelSpec(
                true,
                "./non-existent-models/ner/model.onnx",
                "./non-existent-models/ner/tokenizer.json",
                "./non-existent-models/ner/labels.json",
                512,
                64,
                0.70,
                2,
                MissingModelBehavior.FALLBACK_NOOP,
                NerModelSpec.defaultLabelMapping()
        );
        try (OnnxNerDetectionEngine engine = new OnnxNerDetectionEngine(fallbackConfig)) {
            assertThat(engine.isActive()).isFalse();
            assertThat(engine.labelCount()).isZero();
            assertThat(engine.scan("陳大文住台北市信義區", EnumSet.of(SensitivityType.PERSON_NAME))).isEmpty();
        }

        NerModelSpec failFastConfig = new NerModelSpec(
                true,
                "./non-existent-models/ner/model.onnx",
                "./non-existent-models/ner/tokenizer.json",
                "./non-existent-models/ner/labels.json",
                512,
                64,
                0.70,
                2,
                MissingModelBehavior.FAIL_FAST,
                NerModelSpec.defaultLabelMapping()
        );
        assertThatThrownBy(() -> new OnnxNerDetectionEngine(failFastConfig))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ONNX model file not found");
    }

    /**
     * Feature: NerDetectorAdapter 零明文證據組裝（引擎與遮罩解耦驗證）
     * Scenario: 當底層 NER 引擎辨識出中文姓名與地址時，適配器應透過 DataMaskingEngine 產出不含明文之證據片段
     *   Given 一個回傳 "陳大文" 與 "台北市信義區松仁路100號" 之模擬 OnnxNerDetectionEngine 與真實 DataMaskingEngine
     *   When 呼叫 NerDetectorAdapter.detect
     *   Then 回傳兩筆命中明細，其 maskedSnippet 皆已不可逆遮罩且絕不含原始姓名與完整地址
     */
    @Test
    void shouldAssembleZeroPlaintextMaskedFindingsInNerDetectorAdapter() {
        String content = "收件人陳大文，地址台北市信義區松仁路100號。";
        NerModelSpec disabledBase = new NerModelSpec(
                false, "", "", "", 512, 64, 0.70, 1,
                MissingModelBehavior.FALLBACK_NOOP, NerModelSpec.defaultLabelMapping()
        );
        OnnxNerDetectionEngine stubEngine = new OnnxNerDetectionEngine(disabledBase) {
            @Override
            public List<DetectionMatch> scan(String text, Set<SensitivityType> enabledTypes) {
                return List.of(
                        new DetectionMatch(
                                SensitivityType.PERSON_NAME,
                                new TextSpan(3, 6),
                                new ConfidenceScore(0.92),
                                DETECTOR_NAME
                        ),
                        new DetectionMatch(
                                SensitivityType.ADDRESS,
                                new TextSpan(9, 22),
                                new ConfidenceScore(0.89),
                                DETECTOR_NAME
                        )
                );
            }
        };

        NerDetectorAdapter adapter = new NerDetectorAdapter(stubEngine, new DataMaskingEngine());
        List<DetectionFindingGottenResult> findings = adapter.detect(
                content,
                EnumSet.of(SensitivityType.PERSON_NAME, SensitivityType.ADDRESS)
        );

        assertThat(findings).hasSize(2);
        assertThat(findings.get(0).sensitivityType()).isEqualTo(SensitivityType.PERSON_NAME);
        assertThat(findings.get(0).detectorName()).isEqualTo(OnnxNerDetectionEngine.DETECTOR_NAME);
        assertThat(findings.get(0).maskedSnippet()).doesNotContain("陳大文");
        assertThat(findings.get(1).sensitivityType()).isEqualTo(SensitivityType.ADDRESS);
        assertThat(findings.get(1).maskedSnippet()).doesNotContain("台北市信義區松仁路100號");
    }
}
