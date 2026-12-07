package com.dlp.application.port.out;

import com.dlp.application.shared.dto.AuditGottenResult;
import com.dlp.application.shared.dto.AuditSearchedResult;
import com.dlp.application.shared.dto.AuditStatisticsGottenResult;
import com.dlp.application.shared.query.GetAuditStatisticsQuery;
import com.dlp.application.shared.query.ListAuditQuery;
import com.dlp.application.shared.vo.InspectionId;
import java.util.Optional;

/**
 * 去敏稽核紀錄查詢與統計出站埠（Outbound Port）。
 * <p>
 * 對應 CQRS 讀取端職責，與寫入端 {@link AuditRecorderPort} 分離；
 * 僅接收與回傳應用層 Query、VO 與 DTO，不暴露任何 ORM 實體或資料庫技術物件。
 */
public interface AuditRepositoryPort {

    /**
     * 依複合篩選條件分頁檢索去敏稽核主檔清單（依 {@code inspectedAt DESC} 排序）。
     *
     * @param query 已驗證正規化之複合查詢與分頁條件
     * @return 分頁去敏稽核檢索結果 DTO
     */
    AuditSearchedResult search(ListAuditQuery query);

    /**
     * 依掃描檢查識別碼查詢單筆去敏稽核主檔及其全部已去敏命中明細（依 {@code startIndex ASC} 排序）。
     *
     * @param inspectionId 掃描檢查唯一識別碼
     * @return 單筆去敏稽核完整 DTO（若不存在則回傳 {@link Optional#empty()}）
     */
    Optional<AuditGottenResult> findByIdWithFindings(InspectionId inspectionId);

    /**
     * 依篩選條件聚合去敏稽核事件與命中明細之多維度統計摘要。
     *
     * @param query 統計篩選條件物件
     * @return 去敏稽核統計摘要 DTO
     */
    AuditStatisticsGottenResult summarize(GetAuditStatisticsQuery query);
}
