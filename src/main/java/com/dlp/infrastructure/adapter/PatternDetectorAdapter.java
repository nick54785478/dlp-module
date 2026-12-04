package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.PatternDetectorPort;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.pattern.Re2jPatternDetectionEngine;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * L1 結構化規則與三段式評分偵測出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link PatternDetectorPort}，委派 {@link Re2jPatternDetectionEngine} 執行
 * Google RE2/J 正則初篩、確定性演算法校驗與上下文視窗加權偵測。
 */
@Component
public class PatternDetectorAdapter implements PatternDetectorPort {

    private final Re2jPatternDetectionEngine patternDetectionEngine;

    /**
     * 建立結構化規則偵測出站適配器。
     *
     * @param patternDetectionEngine 底層 RE2/J 規則與校驗偵測引擎
     */
    public PatternDetectorAdapter(Re2jPatternDetectionEngine patternDetectionEngine) {
        this.patternDetectionEngine = Objects.requireNonNull(
                patternDetectionEngine, "patternDetectionEngine must not be null");
    }

    /**
     * 執行 L1 結構化機敏資料規則偵測。
     *
     * @param content      待掃描純文字內容
     * @param enabledTypes 啟用的機敏資料分類集合
     * @return 命中明細清單
     */
    @Override
    public List<DetectionFindingGottenResult> detect(String content, Set<SensitivityType> enabledTypes) {
        return patternDetectionEngine.scan(content, enabledTypes);
    }
}
