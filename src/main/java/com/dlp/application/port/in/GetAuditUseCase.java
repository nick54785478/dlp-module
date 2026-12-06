package com.dlp.application.port.in;

import com.dlp.application.shared.exception.AuditNotFoundException;
import com.dlp.application.shared.query.GetAuditQuery;
import com.dlp.application.shared.view.AuditGottenView;

/**
 * 查詢單筆去敏稽核紀錄與所屬命中明細之入站埠（Inbound Port / UseCase）。
 */
public interface GetAuditUseCase {

    /**
     * 依掃描檢查識別碼查詢單筆去敏稽核完整詳情（包含所有已去敏之命中明細）。
     *
     * @param query 單筆稽核查詢物件
     * @return 單筆去敏稽核詳情唯讀投影視圖
     * @throws AuditNotFoundException 當查無指定檢查識別碼時拋出
     */
    AuditGottenView execute(GetAuditQuery query);
}
