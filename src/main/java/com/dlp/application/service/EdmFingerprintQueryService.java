package com.dlp.application.service;

import com.dlp.application.assembler.EdmFingerprintDtoAssembler;
import com.dlp.application.port.in.GetEdmFingerprintUseCase;
import com.dlp.application.port.in.ListEdmFingerprintUseCase;
import com.dlp.application.port.out.EdmFingerprintRepositoryPort;
import com.dlp.application.shared.dto.EdmFingerprintGottenResult;
import com.dlp.application.shared.dto.EdmFingerprintSearchedResult;
import com.dlp.application.shared.exception.EdmFingerprintNotFoundException;
import com.dlp.application.shared.query.GetEdmFingerprintQuery;
import com.dlp.application.shared.query.ListEdmFingerprintQuery;
import com.dlp.application.shared.view.EdmFingerprintGottenView;
import com.dlp.application.shared.view.EdmFingerprintSearchedView;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 企業精準名單（EDM）指紋庫查詢端應用服務（CQRS QueryService）。
 * <p>
 * 實作 {@link GetEdmFingerprintUseCase} 與 {@link ListEdmFingerprintUseCase}，
 * 以唯讀交易提供單筆查詢與多條件分頁檢索功能，全程僅回傳 64 碼不可逆指紋與無明文中繼資料。
 */
@Service
@Transactional(readOnly = true)
public class EdmFingerprintQueryService implements GetEdmFingerprintUseCase, ListEdmFingerprintUseCase {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 200;

    private final EdmFingerprintRepositoryPort repositoryPort;
    private final EdmFingerprintDtoAssembler dtoAssembler;

    /**
     * 建立 EDM 指紋庫查詢端服務。
     *
     * @param repositoryPort EDM 指紋持久化出站埠
     * @param dtoAssembler   EDM 指紋應用層視圖組裝器
     */
    public EdmFingerprintQueryService(
            EdmFingerprintRepositoryPort repositoryPort,
            EdmFingerprintDtoAssembler dtoAssembler
    ) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
        this.dtoAssembler = Objects.requireNonNull(dtoAssembler, "dtoAssembler must not be null");
    }

    /**
     * 依指紋識別碼查詢單筆 EDM 指紋明細視圖。
     *
     * @param query 單筆指紋查詢物件
     * @return 單筆指紋投影視圖
     * @throws EdmFingerprintNotFoundException 當查無指定指紋識別碼時拋出
     */
    @Override
    public EdmFingerprintGottenView execute(GetEdmFingerprintQuery query) {
        Objects.requireNonNull(query, "query must not be null");
        Objects.requireNonNull(query.fingerprintId(), "fingerprintId must not be null");

        EdmFingerprintGottenResult result = repositoryPort.findById(query.fingerprintId())
                .orElseThrow(() -> new EdmFingerprintNotFoundException(
                        "EDM fingerprint not found: " + query.fingerprintId().value()));
        return dtoAssembler.toView(result);
    }

    /**
     * 依啟用狀態、資料集分類與關鍵字分頁檢索 EDM 指紋庫。
     *
     * @param query 複合分頁查詢物件
     * @return 分頁檢索投影視圖
     */
    @Override
    public EdmFingerprintSearchedView execute(ListEdmFingerprintQuery query) {
        ListEdmFingerprintQuery normalized = normalizeQuery(query);
        EdmFingerprintSearchedResult searched = repositoryPort.search(normalized);
        return dtoAssembler.toSearchedView(searched);
    }

    private static ListEdmFingerprintQuery normalizeQuery(ListEdmFingerprintQuery query) {
        if (query == null) {
            return new ListEdmFingerprintQuery(false, null, null, 0, DEFAULT_PAGE_SIZE);
        }
        int safePage = Math.max(0, query.page());
        int safeSize = query.size() <= 0 ? DEFAULT_PAGE_SIZE : Math.min(query.size(), MAX_PAGE_SIZE);
        return new ListEdmFingerprintQuery(
                query.enabledOnly(),
                query.datasetName(),
                query.keyword(),
                safePage,
                safeSize
        );
    }
}
