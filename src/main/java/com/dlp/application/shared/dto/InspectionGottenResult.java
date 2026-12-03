package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.InspectionId;
import java.time.Instant;
import java.util.List;

/**
 * DLP 掃描檢查執行結果 DTO（Pure Data Carrier）。
 * <p>
 * 承載單次掃描完成後的處置動作、最高風險分數、所有命中明細與處置後文字內容，
 * 由 {@code assembler} 套件負責與領域模型之間的轉換。
 *
 * @param inspectionId     本次檢查唯一識別碼
 * @param action           最終決定的處置動作
 * @param highestScore     本次檢查最高信心分數（無命中時為 0.0）
 * @param findings         所有達標之機敏資料命中結果清單
 * @param processedContent 經過處置後的文字內容（如遮罩或外部加密替換後結果；若為 BLOCK 則可為 null）
 * @param detectedMimeType 實際偵測到的檔案 MIME 類型（純文字掃描時為 text/plain）
 * @param inspectedAt      掃描完成時間
 */
public record InspectionGottenResult(
        InspectionId inspectionId,
        DispositionAction action,
        double highestScore,
        List<DetectionFindingGottenResult> findings,
        String processedContent,
        String detectedMimeType,
        Instant inspectedAt
) {
}
