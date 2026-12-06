package com.dlp.application.shared.view;

import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;

/**
 * 單筆去敏稽核命中明細唯讀投影視圖（Projection View - Pure Data Carrier）。
 *
 * @param findingId       命中明細唯一識別碼
 * @param sensitivityType 命中的機敏資料分類
 * @param startIndex      命中起始字元索引（含）
 * @param endIndex        命中結束字元索引（不含）
 * @param confidenceScore 單筆綜合信心分數（0.0 ~ 1.0）
 * @param detectorName    產出此命中的偵測器名稱
 * @param maskedSnippet   已不可逆遮罩之證據片段（嚴禁含原始明文）
 * @param createdAt       建立時間（UTC）
 */
public record AuditFindingGottenView(
        String findingId,
        SensitivityType sensitivityType,
        int startIndex,
        int endIndex,
        double confidenceScore,
        String detectorName,
        String maskedSnippet,
        Instant createdAt
) {
}
