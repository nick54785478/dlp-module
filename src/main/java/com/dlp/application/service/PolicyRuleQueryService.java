package com.dlp.application.service;

import com.dlp.application.assembler.PolicyRuleDtoAssembler;
import com.dlp.application.port.in.ListPolicyRuleUseCase;
import com.dlp.application.port.out.PolicyRepositoryPort;
import com.dlp.application.port.out.PolicyRuleRepositoryPort;
import com.dlp.application.shared.dto.PolicyRuleOverrideGottenResult;
import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.query.ListPolicyRuleQuery;
import com.dlp.application.shared.view.PolicyRuleOverrideSearchedView;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 策略級規則覆寫讀取端應用服務（CQRS QueryService）。
 * <p>
 * 實作 {@link ListPolicyRuleUseCase}，驗證目標策略存在後回傳該策略目前設定之所有細粒度規則覆寫明細。
 */
@Service
@Transactional(readOnly = true)
public class PolicyRuleQueryService implements ListPolicyRuleUseCase {

    private final PolicyRepositoryPort policyRepositoryPort;
    private final PolicyRuleRepositoryPort policyRuleRepositoryPort;
    private final PolicyRuleDtoAssembler policyRuleDtoAssembler;

    /**
     * 建立策略級規則覆寫讀取端服務。
     *
     * @param policyRepositoryPort     防護策略持久化出站埠
     * @param policyRuleRepositoryPort 策略規則覆寫持久化出站埠
     * @param policyRuleDtoAssembler   策略規則覆寫資料組裝器
     */
    public PolicyRuleQueryService(
            PolicyRepositoryPort policyRepositoryPort,
            PolicyRuleRepositoryPort policyRuleRepositoryPort,
            PolicyRuleDtoAssembler policyRuleDtoAssembler
    ) {
        this.policyRepositoryPort = Objects.requireNonNull(
                policyRepositoryPort, "policyRepositoryPort must not be null");
        this.policyRuleRepositoryPort = Objects.requireNonNull(
                policyRuleRepositoryPort, "policyRuleRepositoryPort must not be null");
        this.policyRuleDtoAssembler = Objects.requireNonNull(
                policyRuleDtoAssembler, "policyRuleDtoAssembler must not be null");
    }

    /**
     * 查詢指定策略下所有規則覆寫之唯讀清單投影視圖。
     *
     * @param query 查詢條件物件
     * @return 策略規則覆寫清單投影視圖
     * @throws NullPointerException    當 {@code query} 或 {@code policyId} 為 {@code null} 時拋出
     * @throws PolicyNotFoundException 當目標防護策略不存在時拋出
     */
    @Override
    public PolicyRuleOverrideSearchedView execute(ListPolicyRuleQuery query) {
        // 1. 驗證查詢參數並確認目標防護策略存在（避免查無策略卻誤回空清單）
        Objects.requireNonNull(query, "query must not be null");
        Objects.requireNonNull(query.policyId(), "policyId must not be null");
        if (policyRepositoryPort.findById(query.policyId()).isEmpty()) {
            throw new PolicyNotFoundException("DLP policy not found: " + query.policyId().value());
        }

        // 2. 載入該策略之所有規則覆寫並交由 Assembler 組裝清單投影視圖
        List<PolicyRuleOverrideGottenResult> overrides = policyRuleRepositoryPort.findByPolicyId(query.policyId());
        return policyRuleDtoAssembler.toSearchedView(query.policyId(), overrides);
    }
}
