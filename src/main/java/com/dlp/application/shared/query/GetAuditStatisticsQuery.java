package com.dlp.application.shared.query;

import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.PolicyId;
import java.time.Instant;

/**
 * 查詢去敏稽核統計摘要查詢物件（CQRS Query - Pure Data Carrier）。
 * <p>
 * 可依策略、輸入管道與 UTC 時間區間聚合非放行事件之處置分佈、管道分佈、機敏分類命中數與偵測器命中數。
 *
 * @param policyId 套用防護策略識別碼（選填）
 * @param channel  資料輸入管道（選填）
 * @param from     統計時間起點（UTC，含，選填）
 * @param to       統計時間終點（UTC，含，選填）
 */
public record GetAuditStatisticsQuery(
        PolicyId policyId,
        ContentChannel channel,
        Instant from,
        Instant to
) {
}
