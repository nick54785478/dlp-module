package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 批次匯入 EDM 指紋回應載體（Pure Data Carrier）。
 *
 * @param datasetName             本批次歸屬之名單資料集分類
 * @param importedCount           成功新增入庫之指紋筆數
 * @param skippedDuplicateCount   因已存在而略過之重複筆數
 * @param totalActiveFingerprints 熱重載後線上啟用中之指紋總筆數
 */
@Schema(description = "批次匯入 EDM 指紋統計回應")
public record EdmFingerprintImportedResource(
        String datasetName,
        int importedCount,
        int skippedDuplicateCount,
        int totalActiveFingerprints
) {
}
