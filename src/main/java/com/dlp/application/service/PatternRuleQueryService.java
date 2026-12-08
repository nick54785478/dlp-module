package com.dlp.application.service;

import com.dlp.application.assembler.PatternRuleDtoAssembler;
import com.dlp.application.port.in.GetPatternRuleUseCase;
import com.dlp.application.port.in.ListPatternRuleUseCase;
import com.dlp.application.port.in.ListPatternValidatorUseCase;
import com.dlp.application.port.out.PatternRuleReloaderPort;
import com.dlp.application.port.out.PatternRuleRepositoryPort;
import com.dlp.application.shared.dto.PatternRuleGottenResult;
import com.dlp.application.shared.dto.PatternRuleSearchedResult;
import com.dlp.application.shared.exception.PatternRuleNotFoundException;
import com.dlp.application.shared.query.GetPatternRuleQuery;
import com.dlp.application.shared.query.ListPatternRuleQuery;
import com.dlp.application.shared.view.PatternRuleGottenView;
import com.dlp.application.shared.view.PatternRuleSearchedView;
import com.dlp.application.shared.view.PatternValidatorSearchedView;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * L1 正則偵測規則與可用驗證器讀取端應用服務（CQRS QueryService）。
 * <p>
 * 實作 {@link GetPatternRuleUseCase}、{@link ListPatternRuleUseCase} 與
 * {@link ListPatternValidatorUseCase}，提供規則檢索與開放式驗證器動態探索能力。
 */
@Service
@Transactional(readOnly = true)
public class PatternRuleQueryService
        implements GetPatternRuleUseCase, ListPatternRuleUseCase, ListPatternValidatorUseCase {

    private final PatternRuleRepositoryPort patternRuleRepositoryPort;
    private final PatternRuleReloaderPort patternRuleReloaderPort;
    private final PatternRuleDtoAssembler patternRuleDtoAssembler;

    /**
     * 建立正則偵測規則讀取端服務。
     *
     * @param patternRuleRepositoryPort 正則規則持久化出站埠
     * @param patternRuleReloaderPort   正則引擎與驗證器探索出站埠
     * @param patternRuleDtoAssembler   正則規則資料組裝器
     */
    public PatternRuleQueryService(
            PatternRuleRepositoryPort patternRuleRepositoryPort,
            PatternRuleReloaderPort patternRuleReloaderPort,
            PatternRuleDtoAssembler patternRuleDtoAssembler
    ) {
        this.patternRuleRepositoryPort = Objects.requireNonNull(
                patternRuleRepositoryPort, "patternRuleRepositoryPort must not be null");
        this.patternRuleReloaderPort = Objects.requireNonNull(
                patternRuleReloaderPort, "patternRuleReloaderPort must not be null");
        this.patternRuleDtoAssembler = Objects.requireNonNull(
                patternRuleDtoAssembler, "patternRuleDtoAssembler must not be null");
    }

    /**
     * 依規則識別碼查詢單筆正則規則唯讀投影視圖。
     *
     * @param query 單筆正則規則查詢物件
     * @return 正則規則唯讀投影視圖
     * @throws NullPointerException         當 {@code query} 或 {@code ruleId} 為 {@code null} 時拋出
     * @throws PatternRuleNotFoundException 當查無指定規則時拋出
     */
    @Override
    public PatternRuleGottenView execute(GetPatternRuleQuery query) {
        // 1. 驗證必要識別碼參數
        Objects.requireNonNull(query, "query must not be null");
        Objects.requireNonNull(query.ruleId(), "ruleId must not be null");

        // 2. 查詢規則明細（查無時拋出 404 對應例外）並交由 Assembler 轉為唯讀視圖
        PatternRuleGottenResult found = patternRuleRepositoryPort.findById(query.ruleId())
                .orElseThrow(() -> new PatternRuleNotFoundException(
                        "Pattern rule not found: " + query.ruleId().value()));
        return patternRuleDtoAssembler.toView(found);
    }

    /**
     * 依複合條件檢索正則規則清單投影視圖。
     *
     * @param query 複合檢索條件物件（為 {@code null} 時回傳全部規則）
     * @return 正則規則清單投影視圖
     */
    @Override
    public PatternRuleSearchedView execute(ListPatternRuleQuery query) {
        // 1. 補齊空查詢為全量條件
        ListPatternRuleQuery effectiveQuery = query == null
                ? new ListPatternRuleQuery(false, null, null, null)
                : query;

        // 2. 執行條件檢索並轉換為清單投影視圖
        PatternRuleSearchedResult searched = patternRuleRepositoryPort.search(effectiveQuery);
        return patternRuleDtoAssembler.toSearchedView(searched);
    }

    /**
     * 查詢目前系統所有已註冊之開放式驗證器（含內建與外掛策略）。
     *
     * @return 可用驗證器清單投影視圖
     */
    @Override
    public PatternValidatorSearchedView execute() {
        // 透過熱重載／探索出站埠取得所有已註冊驗證器描述，並組裝為唯讀清單視圖
        return patternRuleDtoAssembler.toValidatorSearchedView(
                patternRuleReloaderPort.listAvailableValidators());
    }
}
