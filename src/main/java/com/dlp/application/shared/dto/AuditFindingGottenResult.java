package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;

/**
 * 單筆去敏稽核命中明細結果資料傳輸物件（DTO - Pure Data Carrier）。
 * <p>
 * 嚴守零明文落盤與查詢原則，僅承載已不可逆遮罩之 {@code maskedSnippet}、區間座標、信心分數與偵測器來源。
 *
 * @param findingId       命中明細唯一識別碼
 * @param sensitivityType 命中之機敏資料分類
 * @param startIndex      命中起始字元索引（含）
 * @param endIndex        命中結束字元索引（不含）
 * @param confidenceScore 單筆綜合信心分數（0.0 ~ 1.0）
 * @param detectorName    產出此命中的偵測器識別名稱
 * @param maskedSnippet   已不可逆遮罩之簡短證據片段（絕不含原始明文）
 * @param createdAt       明細建立時間（UTC）
 */
public record AuditFindingGottenResult(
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
