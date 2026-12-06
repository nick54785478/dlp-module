package com.dlp.application.shared.view;

import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.List;

/**
 * 單筆去敏掃描稽核唯讀投影視圖（Projection View - Pure Data Carrier）。
 *
 * @param inspectionId     單次掃描檢查唯一識別碼
 * @param traceId          外部請求追蹤識別碼
 * @param policyId         套用之防護策略識別碼
 * @param channel          資料輸入管道
 * @param detectedMimeType 偵測之真實檔案 MIME 類型
 * @param action           最終處置動作
 * @param highestScore     本次掃描最高信心分數
 * @param findingCount     命中機敏資料總筆數
 * @param detectedTypes    命中機敏分類摘要清單
 * @param inspectedAt      掃描完成時間（UTC）
 * @param findings         去敏命中明細唯讀視圖清單
 */
public record AuditGottenView(
        String inspectionId,
        String traceId,
        String policyId,
        ContentChannel channel,
        String detectedMimeType,
        DispositionAction action,
        double highestScore,
        int findingCount,
        List<SensitivityType> detectedTypes,
        Instant inspectedAt,
        List<AuditFindingGottenView> findings
) {
}
