package com.dlp.application.shared.dto;

/**
 * 企業精準名單（EDM）指紋批次匯入完成結果 DTO（Write Result / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Ved + Result} 寫入端結果命名規範，專責回傳 {@code ImportEdmFingerprintUseCase}
 * 批次匯入統計結果。
 *
 * @param datasetName             本次匯入歸屬之資料集分類
 * @param importedCount           成功新增入庫之指紋筆數
 * @param skippedDuplicateCount   因指紋已存在而略過之重複筆數
 * @param totalActiveFingerprints 熱重載完成後目前線上啟用中之指紋總筆數
 */
public record EdmFingerprintImportedResult(
        String datasetName,
        int importedCount,
        int skippedDuplicateCount,
        int totalActiveFingerprints
) {
}
