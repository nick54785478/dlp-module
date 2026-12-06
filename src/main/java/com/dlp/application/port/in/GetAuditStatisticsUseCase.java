package com.dlp.application.port.in;

import com.dlp.application.shared.query.GetAuditStatisticsQuery;
import com.dlp.application.shared.view.AuditStatisticsGottenView;

/**
 * 查詢去敏稽核統計摘要之入站埠（Inbound Port / UseCase）。
 */
public interface GetAuditStatisticsUseCase {

    /**
     * 依策略、管道與時間區間彙整去敏稽核事件與命中明細之統計摘要。
     *
     * @param query 統計篩選條件物件
     * @return 去敏稽核統計摘要唯讀投影視圖
     * @throws IllegalArgumentException 當時間區間起點晚於終點時拋出
     */
    AuditStatisticsGottenView execute(GetAuditStatisticsQuery query);
}
