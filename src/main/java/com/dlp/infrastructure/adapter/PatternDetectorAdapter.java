package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.PatternDetectorPort;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.pattern.Re2jPatternDetectionEngine;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.dlp.infrastructure.engine.shared.DetectionMatch;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * L1 結構化規則與三段式評分偵測出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link PatternDetectorPort}，協調 {@link Re2jPatternDetectionEngine} 執行純偵測與評分，
 * 並於適配層統一透過 {@link DataMaskingEngine} 組裝零明文證據片段，保持偵測引擎與遮罩引擎職責分離。
 */
@Component
public class PatternDetectorAdapter implements PatternDetectorPort {

    private final Re2jPatternDetectionEngine patternDetectionEngine;
    private final DataMaskingEngine dataMaskingEngine;

    /**
     * 建立結構化規則偵測出站適配器。
     *
     * @param patternDetectionEngine 底層 RE2/J 規則與校驗偵測引擎
     * @param dataMaskingEngine      無金鑰不可逆遮罩引擎（用於產出零明文證據片段）
     */
    public PatternDetectorAdapter(
            Re2jPatternDetectionEngine patternDetectionEngine,
            DataMaskingEngine dataMaskingEngine
    ) {
        this.patternDetectionEngine = Objects.requireNonNull(
                patternDetectionEngine, "patternDetectionEngine must not be null");
        this.dataMaskingEngine = Objects.requireNonNull(
                dataMaskingEngine, "dataMaskingEngine must not be null");
    }

    /**
     * 執行 L1 結構化機敏資料規則偵測並組裝零明文命中明細。
     *
     * @param content      待掃描純文字內容
     * @param enabledTypes 啟用的機敏資料分類集合
     * @return 附帶去敏證據片段之命中明細清單
     */
    @Override
    public List<DetectionFindingGottenResult> detect(String content, Set<SensitivityType> enabledTypes) {
        List<DetectionMatch> matches = patternDetectionEngine.scan(content, enabledTypes);
        return DetectionFindingAssembler.toFindings(content, matches, dataMaskingEngine);
    }
}
