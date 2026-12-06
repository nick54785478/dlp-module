package com.dlp.application.port.in;

import com.dlp.application.shared.query.ListAuditQuery;
import com.dlp.application.shared.view.AuditSearchedView;

/**
 * 分頁與多條件檢索去敏稽核紀錄之入站埠（Inbound Port / UseCase）。
 */
public interface ListAuditUseCase {

    /**
     * 依複合條件分頁檢索去敏掃描稽核主檔紀錄（依掃描時間由新至舊排序）。
     *
     * @param query 稽核複合查詢與分頁條件物件
     * @return 分頁去敏稽核紀錄投影視圖
     * @throws IllegalArgumentException 當時間區間起點晚於終點或分頁參數不合法時拋出
     */
    AuditSearchedView execute(ListAuditQuery query);
}
