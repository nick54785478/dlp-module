package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.PatternDetectorPort;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.dto.PolicyRuleOverrideGottenResult;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.pattern.Re2jPatternDetectionEngine;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import com.dlp.infrastructure.engine.detection.pattern.model.PatternScoreOverride;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * L1 結構化規則與三段式評分偵測出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link PatternDetectorPort}，負責將應用層策略覆寫 DTO 轉換為引擎內部
 * {@link PatternScoreOverride}，協調 {@link Re2jPatternDetectionEngine} 執行純偵測與評分，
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
     * 執行 L1 結構化機敏資料規則偵測（套用策略級評分與關鍵字覆寫）並組裝零明文命中明細。
     *
     * @param content         待掃描純文字內容
     * @param enabledTypes    啟用的機敏資料分類集合
     * @param policyOverrides 本次套用策略之規則覆寫對照表（可為空 Map）
     * @return 附帶去敏證據片段之命中明細清單
     */
    @Override
    public List<DetectionFindingGottenResult> detect(
            String content,
            Set<SensitivityType> enabledTypes,
            Map<SensitivityType, PolicyRuleOverrideGottenResult> policyOverrides
    ) {
        Map<SensitivityType, PatternScoreOverride> engineOverrides = toEngineOverrides(policyOverrides);
        List<DetectionMatch> matches = patternDetectionEngine.scan(content, enabledTypes, engineOverrides);
        return DetectionFindingAssembler.toFindings(content, matches, dataMaskingEngine);
    }

    private static Map<SensitivityType, PatternScoreOverride> toEngineOverrides(
            Map<SensitivityType, PolicyRuleOverrideGottenResult> policyOverrides
    ) {
        if (policyOverrides == null || policyOverrides.isEmpty()) {
            return Map.of();
        }
        Map<SensitivityType, PatternScoreOverride> converted = new EnumMap<>(SensitivityType.class);
        for (Map.Entry<SensitivityType, PolicyRuleOverrideGottenResult> entry : policyOverrides.entrySet()) {
            PolicyRuleOverrideGottenResult dto = entry.getValue();
            if (entry.getKey() != null && dto != null) {
                converted.put(entry.getKey(), new PatternScoreOverride(
                        dto.enabled(),
                        dto.baseScore(),
                        dto.validationBoostScore(),
                        dto.contextBoostScore(),
                        dto.contextKeywords()
                ));
            }
        }
        return converted;
    }
}
