package com.dlp.application.shared.dto;

/**
 * 批次匯入 EDM 指紋執行結果 DTO（Pure Data Carrier，遵循 {@code N + Gotten + Result} 命名規範）。
 *
 * @param datasetName             本次匯入歸屬之資料集分類
 * @param importedCount           成功新增入庫之指紋筆數
 * @param skippedDuplicateCount   因指紋已存在而略過之重複筆數
 * @param totalActiveFingerprints 熱重載完成後目前線上啟用中之指紋總筆數
 */
public record EdmFingerprintBatchGottenResult(
        String datasetName,
        int importedCount,
        int skippedDuplicateCount,
        int totalActiveFingerprints
) {
}
