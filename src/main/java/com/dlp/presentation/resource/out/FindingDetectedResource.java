package com.dlp.presentation.resource.out;

import com.dlp.application.shared.vo.SensitivityType;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 單筆機敏資料命中結果回應載體（Outbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵循 {@code N + Ved + Resource} 命名規範，僅提供去敏後的證據片段與風險分數，
 * 不暴露完整機敏明文。
 *
 * @param sensitivityType 命中的機敏資料分類
 * @param startIndex      命中起始字元索引（含）
 * @param endIndex        命中結束字元索引（不含）
 * @param score           綜合信心分數
 * @param detectorName    產出此命中的偵測器識別名稱
 * @param maskedSnippet   已去敏遮罩之證據片段
 */
@Schema(description = "單筆機敏資料偵測命中明細（不含明文）")
public record FindingDetectedResource(
        @Schema(description = "命中的機敏資料分類", example = "TW_NATIONAL_ID")
        SensitivityType sensitivityType,
        @Schema(description = "命中區間於文本中的起始索引（含）", example = "5")
        int startIndex,
        @Schema(description = "命中區間於文本中的結束索引（不含）", example = "15")
        int endIndex,
        @Schema(description = "三段式防誤報驗證後之綜合信心分數（0.0 ~ 1.0）", example = "0.8")
        double score,
        @Schema(description = "產出此命中的偵測器識別名稱", example = "pattern-re2j")
        String detectorName,
        @Schema(description = "已不可逆遮罩之去敏證據片段", example = "TW_NATIONAL_ID:A12****789")
        String maskedSnippet
) {
}
