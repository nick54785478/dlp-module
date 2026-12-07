package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.InspectionId;
import java.time.Instant;
import java.util.List;

/**
 * 純文字機敏資料掃描完成結果 DTO（Write Result / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Ved + Result} 寫入端結果命名規範，專責回傳 {@code InspectTextUseCase}
 * 執行完成後之處置動作、最高風險分數、去敏命中明細與處置後文字內容。
 *
 * @param inspectionId     本次檢查唯一識別碼
 * @param action           最終決定的處置動作
 * @param highestScore     本次檢查最高信心分數（無命中時為 0.0）
 * @param findings         所有達標之機敏資料命中結果清單（僅含去敏證據）
 * @param processedContent 經過處置後的文字內容（如遮罩或外部加密替換後結果；若為 BLOCK 則為 null）
 * @param detectedMimeType 固定標記為 {@code text/plain}
 * @param inspectedAt      掃描完成時間（UTC）
 */
public record TextInspectedResult(
        InspectionId inspectionId,
        DispositionAction action,
        double highestScore,
        List<DetectionFindingGottenResult> findings,
        String processedContent,
        String detectedMimeType,
        Instant inspectedAt
) {
}
