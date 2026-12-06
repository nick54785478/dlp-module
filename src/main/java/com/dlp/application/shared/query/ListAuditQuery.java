package com.dlp.application.shared.query;

import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;

/**
 * 分頁與多條件檢索去敏稽核紀錄查詢物件（CQRS Query - Pure Data Carrier）。
 * <p>
 * 支援依外部追蹤碼、套用策略、輸入管道、處置動作、命中機敏分類與時間區間篩選，
 * 並以 0-based 頁碼與每頁筆數控制回傳分頁。
 *
 * @param traceId         外部請求追蹤識別碼（選填，精準比對）
 * @param policyId        套用防護策略識別碼（選填）
 * @param channel         資料輸入管道（選填）
 * @param action          最終處置動作（選填）
 * @param sensitivityType 命中機敏資料分類篩選（選填）
 * @param from            掃描時間起點（UTC，含，選填）
 * @param to              掃描時間終點（UTC，含，選填）
 * @param page            0-based 分頁頁碼（預設 0）
 * @param size            每頁筆數（預設 20，上限 100）
 */
public record ListAuditQuery(
        String traceId,
        PolicyId policyId,
        ContentChannel channel,
        DispositionAction action,
        SensitivityType sensitivityType,
        Instant from,
        Instant to,
        int page,
        int size
) {
}
