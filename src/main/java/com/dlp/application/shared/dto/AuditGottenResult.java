package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.InspectionId;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.List;

/**
 * 單筆去敏掃描稽核紀錄資料傳輸物件（DTO - Pure Data Carrier）。
 * <p>
 * 清單查詢時 {@code findings} 可為空清單以降低傳輸負載；單筆詳情查詢時則完整附帶該次掃描所有去敏命中明細。
 *
 * @param inspectionId     單次掃描檢查唯一識別碼
 * @param traceId          外部請求追蹤識別碼（可為 {@code null}）
 * @param policyId         本次套用之防護策略識別碼
 * @param channel          資料輸入管道
 * @param detectedMimeType 真實偵測之檔案 MIME 類型（純文字為 {@code text/plain}）
 * @param action           最終處置動作
 * @param highestScore     本次掃描最高信心分數
 * @param findingCount     命中機敏資料總筆數
 * @param detectedTypes    命中之不重複機敏分類摘要清單
 * @param inspectedAt      掃描完成時間（UTC）
 * @param findings         去敏命中明細清單（單筆詳情查詢時回填，清單查詢時為空清單）
 */
public record AuditGottenResult(
        InspectionId inspectionId,
        String traceId,
        PolicyId policyId,
        ContentChannel channel,
        String detectedMimeType,
        DispositionAction action,
        double highestScore,
        int findingCount,
        List<SensitivityType> detectedTypes,
        Instant inspectedAt,
        List<AuditFindingGottenResult> findings
) {
}
