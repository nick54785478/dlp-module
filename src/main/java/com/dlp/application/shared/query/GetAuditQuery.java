package com.dlp.application.shared.query;

import com.dlp.application.shared.vo.InspectionId;

/**
 * 查詢單筆去敏稽核紀錄完整明細查詢物件（CQRS Query - Pure Data Carrier）。
 *
 * @param inspectionId 單次掃描檢查唯一識別碼
 */
public record GetAuditQuery(
        InspectionId inspectionId
) {
}
