package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.NerDetectorPort;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.ner.OnnxNerDetectionEngine;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * L2 本地端命名實體辨識（NER）出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link NerDetectorPort}，協調純偵測引擎 {@link OnnxNerDetectionEngine} 與不可逆遮罩引擎
 * {@link DataMaskingEngine}，於適配層統一透過 {@link DetectionFindingAssembler} 組裝零明文命中證據，
 * 保持底層 ONNX 推論引擎與遮罩引擎職責徹底分離。
 * <p>
 * 本類別由 {@code DlpL2AiConfig} 依據 {@code dlp.ner.enabled=true} 條件式註冊為 Spring Bean；
 * 預設關閉時由 {@code DlpOptionalPortConfig} 提供零成本 No-op 適配器。
 */
public class NerDetectorAdapter implements NerDetectorPort {

    private final OnnxNerDetectionEngine nerDetectionEngine;
    private final DataMaskingEngine dataMaskingEngine;

    /**
     * 建立 L2 本地 NER 出站適配器。
     *
     * @param nerDetectionEngine 底層 ONNX Runtime + DJL 分詞純偵測引擎
     * @param dataMaskingEngine  無金鑰不可逆遮罩引擎（用於產出零明文證據片段）
     */
    public NerDetectorAdapter(
            OnnxNerDetectionEngine nerDetectionEngine,
            DataMaskingEngine dataMaskingEngine
    ) {
        this.nerDetectionEngine = Objects.requireNonNull(nerDetectionEngine, "nerDetectionEngine must not be null");
        this.dataMaskingEngine = Objects.requireNonNull(dataMaskingEngine, "dataMaskingEngine must not be null");
    }

    /**
     * 執行本地 ONNX NER 實體辨識並組裝附帶去敏證據之命中明細清單。
     *
     * @param content      待掃描純文字內容
     * @param enabledTypes 本次掃描啟用之非結構化實體分類集合（如 {@code PERSON_NAME}、{@code ADDRESS}、{@code ORGANIZATION}）
     * @return 附帶不可逆遮罩證據片段之命中明細清單
     */
    @Override
    public List<DetectionFindingGottenResult> detect(String content, Set<SensitivityType> enabledTypes) {
        List<DetectionMatch> matches = nerDetectionEngine.scan(content, enabledTypes);
        return DetectionFindingAssembler.toFindings(content, matches, dataMaskingEngine);
    }
}
