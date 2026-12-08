package com.dlp.application.service;

import com.dlp.application.assembler.PolicyDtoAssembler;
import com.dlp.application.port.in.GetPolicyUseCase;
import com.dlp.application.port.in.ListPolicyUseCase;
import com.dlp.application.port.out.PolicyRepositoryPort;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.dto.PolicySearchedResult;
import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.query.GetPolicyQuery;
import com.dlp.application.shared.query.ListPolicyQuery;
import com.dlp.application.shared.view.PolicyGottenView;
import com.dlp.application.shared.view.PolicySearchedView;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DLP 防護策略讀取端應用服務（CQRS QueryService）。
 * <p>
 * 實作 {@link GetPolicyUseCase} 與 {@link ListPolicyUseCase}，
 * 透過 {@link PolicyRepositoryPort} 查詢策略並交由 {@link PolicyDtoAssembler} 轉為唯讀投影視圖。
 */
@Service
@Transactional(readOnly = true)
public class PolicyQueryService implements GetPolicyUseCase, ListPolicyUseCase {

    private final PolicyRepositoryPort policyRepositoryPort;
    private final PolicyDtoAssembler policyDtoAssembler;

    /**
     * 建立防護策略讀取端服務。
     *
     * @param policyRepositoryPort 防護策略持久化出站埠
     * @param policyDtoAssembler   策略資料組裝器
     */
    public PolicyQueryService(
            PolicyRepositoryPort policyRepositoryPort,
            PolicyDtoAssembler policyDtoAssembler
    ) {
        this.policyRepositoryPort = Objects.requireNonNull(policyRepositoryPort, "policyRepositoryPort must not be null");
        this.policyDtoAssembler = Objects.requireNonNull(policyDtoAssembler, "policyDtoAssembler must not be null");
    }

    /**
     * 依策略識別碼查詢單一防護策略投影視圖。
     *
     * @param query 查詢單一策略之 Query 物件
     * @return 防護策略讀取投影視圖
     * @throws NullPointerException    當 {@code query} 或 {@code policyId} 為 {@code null} 時拋出
     * @throws PolicyNotFoundException 當查無指定策略時拋出
     */
    @Override
    public PolicyGottenView execute(GetPolicyQuery query) {
        // 1. 驗證查詢條件與策略識別碼非空
        Objects.requireNonNull(query, "query must not be null");
        Objects.requireNonNull(query.policyId(), "policyId must not be null");

        // 2. 載入目標策略（查無時拋出 404 對應例外）並轉為唯讀投影視圖
        PolicyGottenResult found = policyRepositoryPort.findById(query.policyId())
                .orElseThrow(() -> new PolicyNotFoundException(
                        "DLP policy not found: " + query.policyId().value()));
        return policyDtoAssembler.toView(found);
    }

    /**
     * 依條件檢索防護策略清單投影視圖。
     *
     * @param query 檢索策略清單之 Query 物件
     * @return 防護策略清單投影視圖
     */
    @Override
    public PolicySearchedView execute(ListPolicyQuery query) {
        // 委派持久化埠執行條件篩選，並由 Assembler 轉換為清單投影視圖
        PolicySearchedResult searched = policyRepositoryPort.search(query);
        return policyDtoAssembler.toSearchedView(searched);
    }
}
