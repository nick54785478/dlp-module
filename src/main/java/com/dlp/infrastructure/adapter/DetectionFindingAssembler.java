package com.dlp.infrastructure.adapter;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import java.util.List;
import java.util.Objects;

/**
 * 基礎設施適配層共用命中組裝器（Package-Private Helper）。
 * <p>
 * 負責協調各偵測引擎產出之純命中結果（{@link DetectionMatch}）與無金鑰遮罩引擎
 * （{@link DataMaskingEngine}），統一在資料離開 Outbound Port 邊界前完成零明文證據
 * （{@code maskedSnippet}）轉換，徹底解除偵測引擎與遮罩引擎之間的水平耦合。
 */
final class DetectionFindingAssembler {

    private DetectionFindingAssembler() {
    }

    /**
     * 將底層偵測引擎回傳的純命中清單轉換為應用層零明文命中結果 DTO 清單。
     *
     * @param content       原始待掃描純文字內容
     * @param matches       偵測引擎產出之純命中清單
     * @param maskingEngine 無金鑰不可逆遮罩引擎
     * @return 皆已附帶去敏證據片段之命中明細清單
     */
    static List<DetectionFindingGottenResult> toFindings(
            String content,
            List<DetectionMatch> matches,
            DataMaskingEngine maskingEngine
    ) {
        Objects.requireNonNull(maskingEngine, "maskingEngine must not be null");
        if (content == null || matches == null || matches.isEmpty()) {
            return List.of();
        }
        return matches.stream()
                .map(match -> {
                    int start = Math.clamp(match.span().startIndex(), 0, content.length());
                    int end = Math.clamp(match.span().endIndex(), start, content.length());
                    String matchedText = content.substring(start, end);
                    String maskedSnippet = maskingEngine.buildMaskedSnippet(match.sensitivityType(), matchedText);
                    return new DetectionFindingGottenResult(
                            match.sensitivityType(),
                            match.span(),
                            match.score(),
                            match.detectorName(),
                            maskedSnippet
                    );
                })
                .toList();
    }
}
