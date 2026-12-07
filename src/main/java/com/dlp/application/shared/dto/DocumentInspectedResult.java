package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.InspectionId;
import java.time.Instant;
import java.util.List;

/**
 * 文件檔案機敏資料掃描完成結果 DTO（Write Result / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Ved + Result} 寫入端結果命名規範，專責回傳 {@code InspectDocumentUseCase}
 * 執行完成後之檔案資訊、真實 MIME 類型、處置動作、最高風險分數與去敏命中明細。
 *
 * @param inspectionId     本次檢查唯一識別碼
 * @param fileName         上傳之原始檔案名稱
 * @param detectedMimeType 依 Magic Bytes 辨識之真實檔案 MIME 類型
 * @param action           最終決定的處置動作
 * @param highestScore     本次檢查最高信心分數（無命中時為 0.0）
 * @param findings         所有達標之機敏資料命中結果清單（僅含去敏證據）
 * @param processedContent 經過處置後的抽取文字內容（若為 BLOCK 則為 null）
 * @param inspectedAt      掃描完成時間（UTC）
 */
public record DocumentInspectedResult(
        InspectionId inspectionId,
        String fileName,
        String detectedMimeType,
        DispositionAction action,
        double highestScore,
        List<DetectionFindingGottenResult> findings,
        String processedContent,
        Instant inspectedAt
) {
}
