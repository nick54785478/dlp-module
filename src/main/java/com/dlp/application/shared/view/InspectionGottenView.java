package com.dlp.application.shared.view;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.Set;

/**
 * 單次掃描檢查查詢投影視圖（Projection / Pure Data Carrier）。
 * <p>
 * 提供查詢端（CQRS Read Side）讀取檢查結果摘要，不包含未遮罩之機敏明文。
 *
 * @param inspectionId     檢查識別碼字串
 * @param action           最終處置動作
 * @param highestScore     最高偵測信心分數
 * @param findingCount     命中機敏資料筆數
 * @param detectedTypes    命中機敏資料分類集合
 * @param detectedMimeType 真實檔案 MIME 類型
 * @param inspectedAt      掃描完成時間
 */
public record InspectionGottenView(
        String inspectionId,
        DispositionAction action,
        double highestScore,
        int findingCount,
        Set<SensitivityType> detectedTypes,
        String detectedMimeType,
        Instant inspectedAt
) {
}
