package com.dlp.presentation.resource.out;

import com.dlp.application.shared.vo.DispositionAction;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * 文件檔案機敏資料掃描完成回應載體（Outbound Resource / Pure Data Carrier）。
 * <p>
 * 嚴格遵循 {@code N + Ved + Resource} 命名規範，僅作為純資料載體，不包含任何轉換邏輯；
 * 除標準處置動作、風險分數與去敏明細外，額外回傳原始檔名與依 Magic Bytes 辨識之真實 MIME 類型，
 * 便於前端或上游閘道判別是否存在假副檔名繞過行為。
 *
 * @param inspectionId     本次檢查唯一識別碼
 * @param fileName         上傳之原始檔案名稱
 * @param detectedMimeType 依 Magic Bytes 辨識之真實 MIME 類型
 * @param action           最終處置動作
 * @param highestScore     本次檢查最高信心分數
 * @param findings         達標之去敏命中明細清單
 * @param processedContent 處置後抽取文字內容（若為 BLOCK 則為 null）
 * @param inspectedAt      掃描完成時間
 */
@Schema(description = "文件檔案機敏資料掃描處置結果")
public record DocumentInspectedResource(
        @Schema(description = "本次掃描檢查唯一識別碼", example = "insp-8b1e2f9c-1234-4a5b-9c0d-ef1234567890")
        String inspectionId,
        @Schema(description = "上傳之原始檔案名稱", example = "customer-report.zip")
        String fileName,
        @Schema(description = "依 Magic Bytes 辨識出之真實 MIME 類型", example = "application/zip")
        String detectedMimeType,
        @Schema(description = "最終決定的處置動作（ALLOW / AUDIT / MASK / DELEGATE_ENCRYPT / BLOCK）", example = "BLOCK")
        DispositionAction action,
        @Schema(description = "本次掃描所有命中項目中的最高信心分數", example = "1.0")
        double highestScore,
        @Schema(description = "達告警門檻之機敏資料命中明細清單")
        List<FindingDetectedResource> findings,
        @Schema(description = "處置後之抽取文字內容（BLOCK 阻斷時回傳 null）", nullable = true)
        String processedContent,
        @Schema(description = "掃描完成時間（UTC）")
        Instant inspectedAt
) {
}
