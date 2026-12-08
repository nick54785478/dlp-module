package com.dlp.application.service;

import com.dlp.application.assembler.AuditDtoAssembler;
import com.dlp.application.port.in.GetAuditStatisticsUseCase;
import com.dlp.application.port.in.GetAuditUseCase;
import com.dlp.application.port.in.ListAuditUseCase;
import com.dlp.application.port.out.AuditRepositoryPort;
import com.dlp.application.shared.dto.AuditGottenResult;
import com.dlp.application.shared.dto.AuditSearchedResult;
import com.dlp.application.shared.dto.AuditStatisticsGottenResult;
import com.dlp.application.shared.exception.AuditNotFoundException;
import com.dlp.application.shared.query.GetAuditQuery;
import com.dlp.application.shared.query.GetAuditStatisticsQuery;
import com.dlp.application.shared.query.ListAuditQuery;
import com.dlp.application.shared.view.AuditGottenView;
import com.dlp.application.shared.view.AuditSearchedView;
import com.dlp.application.shared.view.AuditStatisticsGottenView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;

/**
 * 去敏稽核紀錄檢索與統計讀取端應用服務（CQRS QueryService）。
 * <p>
 * 實作 {@link ListAuditUseCase}、{@link GetAuditUseCase} 與 {@link GetAuditStatisticsUseCase}：
 * <ul>
 *   <li>檢核查詢時間區間（{@code from <= to}）與分頁邊界（{@code page >= 0}、{@code 1 <= size <= 100}）。</li>
 *   <li>透過 {@link AuditRepositoryPort} 執行去敏稽核主檔分頁查詢、單筆詳情連同去敏明細查詢與多維度統計聚合。</li>
 *   <li>嚴守零明文查詢原則，所有回傳視圖皆僅包含去敏摘要與已遮罩證據片段。</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class AuditQueryService implements ListAuditUseCase, GetAuditUseCase, GetAuditStatisticsUseCase {

    /**
     * 預設每頁筆數
     */
    public static final int DEFAULT_PAGE_SIZE = 20;

    /**
     * 單頁最大允許筆數（避免單次查詢載入過多資料）
     */
    public static final int MAX_PAGE_SIZE = 100;

    private final AuditRepositoryPort auditRepositoryPort;
    private final AuditDtoAssembler auditDtoAssembler;

    /**
     * 建立去敏稽核讀取端應用服務。
     *
     * @param auditRepositoryPort 去敏稽核查詢與統計出站埠
     * @param auditDtoAssembler   去敏稽核資料組裝器
     */
    public AuditQueryService(
        AuditRepositoryPort auditRepositoryPort,
        AuditDtoAssembler auditDtoAssembler
    ) {
        this.auditRepositoryPort = Objects.requireNonNull(
            auditRepositoryPort, "auditRepositoryPort must not be null");
        this.auditDtoAssembler = Objects.requireNonNull(
            auditDtoAssembler, "auditDtoAssembler must not be null");
    }

    /**
     * 依複合篩選條件分頁檢索去敏稽核紀錄主檔清單。
     *
     * @param query 複合查詢與分頁條件物件（為 {@code null} 時採用預設第 0 頁、每頁 20 筆）
     * @return 分頁去敏稽核投影視圖
     * @throws IllegalArgumentException 當頁碼為負數、每頁筆數超出 1 ~ 100 或時間區間非法時拋出
     */
    @Override
    public AuditSearchedView execute(ListAuditQuery query) {
        // 1. 補齊預設分頁查詢條件，並驗證頁碼、單頁上限與起訖時間區間合法性
        ListAuditQuery effective = query == null
            ? new ListAuditQuery(null, null, null, null, null, null, null, 0, DEFAULT_PAGE_SIZE)
            : query;
        validatePagination(effective.page(), effective.size());
        validateTimeRange(effective.from(), effective.to());

        // 2. 透過出站埠執行分頁檢索，並交由 Assembler 轉換為唯讀投影視圖
        AuditSearchedResult searched = auditRepositoryPort.search(effective);
        return auditDtoAssembler.toSearchedView(searched);
    }

    /**
     * 依掃描檢查識別碼查詢單筆去敏稽核詳情與所有已去敏命中明細。
     *
     * @param query 單筆稽核查詢物件
     * @return 單筆去敏稽核完整投影視圖
     * @throws NullPointerException   當 {@code query} 或 {@code inspectionId} 為 {@code null} 時拋出
     * @throws AuditNotFoundException 當查無指定檢查識別碼時拋出
     */
    @Override
    public AuditGottenView execute(GetAuditQuery query) {
        // 1. 驗證必要識別碼參數
        Objects.requireNonNull(query, "query must not be null");
        Objects.requireNonNull(query.inspectionId(), "inspectionId must not be null");

        // 2. 載入稽核主檔與關聯之去敏命中明細，查無紀錄時拋出業務例外（對應 HTTP 404）
        AuditGottenResult found = auditRepositoryPort.findByIdWithFindings(query.inspectionId())
            .orElseThrow(() -> new AuditNotFoundException(
                "Inspection audit record not found: " + query.inspectionId().value()));

        // 3. 轉換為唯讀詳情視圖回傳（嚴守零明文原則）
        return auditDtoAssembler.toView(found);
    }

    /**
     * 依選填策略、管道與時間區間彙整去敏稽核統計摘要。
     *
     * @param query 統計篩選條件物件（為 {@code null} 時統計全量稽核紀錄）
     * @return 去敏稽核統計摘要投影視圖
     * @throws IllegalArgumentException 當時間區間起點晚於終點時拋出
     */
    @Override
    public AuditStatisticsGottenView execute(GetAuditStatisticsQuery query) {
        // 1. 補齊空查詢為全量條件，並檢核時間區間起訖順序
        GetAuditStatisticsQuery effective = query == null
            ? new GetAuditStatisticsQuery(null, null, null, null)
            : query;
        validateTimeRange(effective.from(), effective.to());

        // 2. 委派持久化埠執行多維度統計聚合並轉換為統計投影視圖
        AuditStatisticsGottenResult statistics = auditRepositoryPort.summarize(effective);
        return auditDtoAssembler.toStatisticsView(statistics);
    }

    /**
     * 檢核分頁參數邊界（頁碼不得為負、每頁筆數須介於 1 與 {@value #MAX_PAGE_SIZE} 之間）。
     *
     * @param page 頁碼（從 0 起算）
     * @param size 每頁筆數
     * @throws IllegalArgumentException 當頁碼或每頁筆數超出允許範圍時拋出
     */
    private static void validatePagination(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page must be >= 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
        }
    }

    /**
     * 檢核查詢時間區間合法性，確保起始時間不晚於結束時間。
     *
     * @param from 查詢起點（可為 {@code null}）
     * @param to   查詢終點（可為 {@code null}）
     * @throws IllegalArgumentException 當 {@code from} 晚於 {@code to} 時拋出
     */
    private static void validateTimeRange(Instant from, Instant to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("from must not be after to");
        }
    }
}
