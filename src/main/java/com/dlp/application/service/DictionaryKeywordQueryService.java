package com.dlp.application.service;

import com.dlp.application.assembler.DictionaryKeywordDtoAssembler;
import com.dlp.application.port.in.GetDictionaryKeywordUseCase;
import com.dlp.application.port.in.ListDictionaryKeywordUseCase;
import com.dlp.application.port.out.DictionaryKeywordRepositoryPort;
import com.dlp.application.shared.dto.DictionaryKeywordGottenResult;
import com.dlp.application.shared.dto.DictionaryKeywordSearchedResult;
import com.dlp.application.shared.exception.DictionaryKeywordNotFoundException;
import com.dlp.application.shared.query.GetDictionaryKeywordQuery;
import com.dlp.application.shared.query.ListDictionaryKeywordQuery;
import com.dlp.application.shared.view.DictionaryKeywordGottenView;
import com.dlp.application.shared.view.DictionaryKeywordSearchedView;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 敏感詞典讀取端應用服務（CQRS QueryService）。
 * <p>
 * 實作 {@link GetDictionaryKeywordUseCase} 與 {@link ListDictionaryKeywordUseCase}，
 * 提供單筆詞彙明細查詢與依啟用狀態、分類、關鍵字之複合檢索能力。
 */
@Service
@Transactional(readOnly = true)
public class DictionaryKeywordQueryService implements GetDictionaryKeywordUseCase, ListDictionaryKeywordUseCase {

    private final DictionaryKeywordRepositoryPort repositoryPort;
    private final DictionaryKeywordDtoAssembler assembler;

    /**
     * 建立敏感詞典讀取端服務。
     *
     * @param repositoryPort 敏感詞典持久化出站埠
     * @param assembler      敏感詞典資料組裝器
     */
    public DictionaryKeywordQueryService(
            DictionaryKeywordRepositoryPort repositoryPort,
            DictionaryKeywordDtoAssembler assembler
    ) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
        this.assembler = Objects.requireNonNull(assembler, "assembler must not be null");
    }

    /**
     * 依詞彙識別碼查詢單筆敏感詞彙唯讀投影視圖。
     *
     * @param query 單筆查詢物件
     * @return 單筆敏感詞彙唯讀視圖
     * @throws NullPointerException               當 {@code query} 或 {@code keywordId} 為 {@code null} 時拋出
     * @throws DictionaryKeywordNotFoundException 當查無指定詞彙時拋出
     */
    @Override
    public DictionaryKeywordGottenView execute(GetDictionaryKeywordQuery query) {
        // 1. 驗證查詢條件與目標詞彙識別碼非空
        Objects.requireNonNull(query, "query must not be null");
        Objects.requireNonNull(query.keywordId(), "keywordId must not be null");

        // 2. 自儲存庫讀取單筆詞彙，查無資料時拋出業務例外（對應 HTTP 404）並轉為唯讀視圖
        DictionaryKeywordGottenResult found = repositoryPort.findById(query.keywordId())
                .orElseThrow(() -> new DictionaryKeywordNotFoundException(
                        "Dictionary keyword not found: " + query.keywordId().value()));
        return assembler.toView(found);
    }

    /**
     * 依複合條件檢索敏感詞典清單唯讀投影視圖。
     *
     * @param query 複合檢索條件物件（為 {@code null} 時查詢全量詞典）
     * @return 敏感詞典清單投影視圖
     */
    @Override
    public DictionaryKeywordSearchedView execute(ListDictionaryKeywordQuery query) {
        // 1. 若未傳入篩選條件則建立預設全量查詢物件
        ListDictionaryKeywordQuery effectiveQuery = query == null
                ? new ListDictionaryKeywordQuery(false, null, null)
                : query;

        // 2. 透過持久化埠執行複合條件檢索，並由 Assembler 組裝清單投影視圖
        DictionaryKeywordSearchedResult searched = repositoryPort.search(effectiveQuery);
        return assembler.toSearchedView(searched);
    }
}
