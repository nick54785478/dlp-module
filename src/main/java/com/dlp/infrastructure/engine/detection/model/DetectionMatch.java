package com.dlp.infrastructure.engine.detection.model;

import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import java.util.Objects;

/**
 * 本機偵測引擎純命中結果模型（Detection Engine Shared Model）。
 * <p>
 * 僅封裝偵測演算法本身產出的四項核心資訊（機敏分類、半開字元區間、信心分數與偵測器名稱），
 * 不包含任何遮罩後證據片段，藉此將「偵測引擎（{@code engine/detection}）」與
 * 「無金鑰遮罩引擎（{@code engine/masking}）」徹底解耦；後續由 {@code infrastructure/adapter}
 * 統一協調遮罩引擎轉換為零明文之 {@code DetectionFindingGottenResult}。
 *
 * @param sensitivityType 命中的機敏資料分類
 * @param span            命中位置之半開字元區間 {@code [startIndex, endIndex)}
 * @param score           單筆命中之綜合信心分數（0.0 ~ 1.0）
 * @param detectorName    產出此筆命中的偵測引擎識別名稱
 */
public record DetectionMatch(
        SensitivityType sensitivityType,
        TextSpan span,
        ConfidenceScore score,
        String detectorName
) {

    /**
     * 建立純命中結果並驗證必要欄位非空。
     *
     * @throws NullPointerException     當 {@code sensitivityType}、{@code span} 或 {@code score} 為 {@code null} 時拋出
     * @throws IllegalArgumentException 當 {@code detectorName} 為空或空白時拋出
     */
    public DetectionMatch {
        Objects.requireNonNull(sensitivityType, "sensitivityType must not be null");
        Objects.requireNonNull(span, "span must not be null");
        Objects.requireNonNull(score, "score must not be null");
        if (detectorName == null || detectorName.isBlank()) {
            throw new IllegalArgumentException("detectorName must not be blank");
        }
    }
}
