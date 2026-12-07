package com.dlp.presentation.resource.out;

import com.dlp.application.shared.vo.DispositionAction;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * 純文字機敏資料掃描完成回應載體（Outbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵循 {@code N + Ved + Resource} 命名規範，封裝最終處置動作、風險分數、
 * 命中去敏明細與處置後文字內容。
 *
 * @param inspectionId     本次檢查唯一識別碼
 * @param action           最終處置動作
 * @param highestScore     本次檢查最高信心分數
 * @param findings         達標之去敏命中明細清單
 * @param processedContent 處置後文字內容（若為 BLOCK 則為 null）
 * @param detectedMimeType 實際偵測 MIME 類型
 * @param inspectedAt      掃描完成時間
 */
@Schema(description = "純文字機敏資料掃描處置結果")
public record TextInspectedResource(
        @Schema(description = "本次掃描檢查唯一識別碼", example = "insp-8b1e2f9c-1234-4a5b-9c0d-ef1234567890")
        String inspectionId,
        @Schema(description = "最終決定的處置動作（ALLOW / AUDIT / MASK / DELEGATE_ENCRYPT / BLOCK）", example = "MASK")
        DispositionAction action,
        @Schema(description = "本次掃描所有命中項目中的最高信心分數", example = "0.8")
        double highestScore,
        @Schema(description = "達告警門檻之機敏資料命中明細清單")
        List<FindingDetectedResource> findings,
        @Schema(description = "處置後之文字內容（BLOCK 阻斷時回傳 null）", example = "人員編號 A12****789 已核發通行證", nullable = true)
        String processedContent,
        @Schema(description = "實際偵測之內容 MIME 類型", example = "text/plain")
        String detectedMimeType,
        @Schema(description = "掃描完成時間（UTC）")
        Instant inspectedAt
) {
}
