package com.dlp.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.port.in.CreatePolicyUseCase;
import com.dlp.application.port.in.DeletePolicyRuleUseCase;
import com.dlp.application.port.in.InspectTextUseCase;
import com.dlp.application.port.in.ListPolicyRuleUseCase;
import com.dlp.application.port.in.UpsertPolicyRuleUseCase;
import com.dlp.application.shared.command.CreatePolicyCommand;
import com.dlp.application.shared.command.DeletePolicyRuleCommand;
import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.command.UpsertPolicyRuleCommand;
import com.dlp.application.shared.dto.InspectionGottenResult;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.dto.PolicyRuleOverrideGottenResult;
import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.exception.PolicyRuleNotFoundException;
import com.dlp.application.shared.query.ListPolicyRuleQuery;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.view.PolicyRuleOverrideSearchedView;
import com.dlp.config.config.DlpDefaultPolicyConfig;
import com.dlp.config.init.DlpSampleDataInitializer;
import com.dlp.infrastructure.adapter.PolicyRuleRepositoryAdapter;
import com.dlp.infrastructure.persistence.audit.repository.InspectionAuditJpaRepository;
import com.dlp.infrastructure.persistence.finding.repository.InspectionFindingJpaRepository;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import com.dlp.infrastructure.persistence.rule.repository.PolicyRuleJpaRepository;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 策略級規則覆寫（{@link UpsertPolicyRuleUseCase}、{@link ListPolicyRuleUseCase}、
 * {@link DeletePolicyRuleUseCase}）與即時掃描管線串接之 BDD 整合測試（P3-12）。
 */
@SpringBootTest
class PolicyRuleOverrideUseCaseTests {

    private static final Set<String> SEEDED_POLICY_IDS = Set.of(
            DlpDefaultPolicyConfig.DEFAULT_POLICY_ID,
            DlpSampleDataInitializer.AI_STRICT_POLICY_ID,
            DlpSampleDataInitializer.INTERNAL_AUDIT_POLICY_ID
    );

    @Autowired
    private CreatePolicyUseCase createPolicyUseCase;

    @Autowired
    private UpsertPolicyRuleUseCase upsertPolicyRuleUseCase;

    @Autowired
    private ListPolicyRuleUseCase listPolicyRuleUseCase;

    @Autowired
    private DeletePolicyRuleUseCase deletePolicyRuleUseCase;

    @Autowired
    private InspectTextUseCase inspectTextUseCase;

    @Autowired
    private PolicyJpaRepository policyJpaRepository;

    @Autowired
    private PolicyRuleJpaRepository policyRuleJpaRepository;

    @Autowired
    private PolicyRuleRepositoryAdapter policyRuleRepositoryAdapter;

    @Autowired
    private InspectionAuditJpaRepository inspectionAuditJpaRepository;

    @Autowired
    private InspectionFindingJpaRepository inspectionFindingJpaRepository;

    @AfterEach
    void tearDown() {
        inspectionFindingJpaRepository.deleteAll();
        inspectionAuditJpaRepository.deleteAll();
        policyJpaRepository.findAll().stream()
                .filter(p -> !SEEDED_POLICY_IDS.contains(p.getPolicyId()))
                .forEach(p -> {
                    policyRuleJpaRepository.deleteAll(policyRuleJpaRepository.findByPolicyId(p.getPolicyId()));
                    policyJpaRepository.deleteById(p.getPolicyId());
                });
        policyRuleRepositoryAdapter.clearCache();
    }

    /**
     * Feature: 策略級三段評分與上下文關鍵字覆寫即時生效且策略間隔離
     * Scenario: 同一份含台灣公司統編之文本於預設策略為 AUDIT，但在設定調高分數之專屬策略下立即升級為 BLOCK
     *   Given 一份僅含合法 8 碼統編 "單據 24536806 確認" 的文本與一套新建的財務稽核策略
     *   When 針對該財務策略將 TW_UNIFIED_BUSINESS_NO 基礎分覆寫為 0.55、校驗加分 0.40（合計 0.95）並新增專屬上下文詞
     *   Then 財務策略掃描該文本立即觸發 BLOCK (0.95)，而預設策略仍維持 AUDIT (0.60) 不受影響
     */
    @Test
    void shouldApplyPolicyScoreOverrideWithoutAffectingDefaultPolicy() {
        PolicyGottenResult financePolicy = createCustomPolicy("finance-ubn-strict-policy");
        String text = "單據 24536806 確認";

        // 預設策略：無上下文統編 0.30 + 0.30 = 0.60 → AUDIT
        InspectionGottenResult defaultBefore = inspect(null, text);
        assertThat(defaultBefore.action()).isEqualTo(DispositionAction.AUDIT);
        assertThat(defaultBefore.highestScore()).isEqualTo(0.6);

        // 對財務策略覆寫 TW_UNIFIED_BUSINESS_NO 分數（0.55 + 0.40 = 0.95 >= 0.90 → BLOCK）
        PolicyRuleOverrideGottenResult saved = upsertPolicyRuleUseCase.execute(new UpsertPolicyRuleCommand(
                financePolicy.policyId(),
                SensitivityType.TW_UNIFIED_BUSINESS_NO,
                true,
                0.55,
                0.40,
                0.05,
                List.of("專案代號")
        ));
        assertThat(saved.sensitivityType()).isEqualTo(SensitivityType.TW_UNIFIED_BUSINESS_NO);
        assertThat(saved.baseScore()).isEqualTo(0.55);

        InspectionGottenResult financeResult = inspect(financePolicy.policyId(), text);
        assertThat(financeResult.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(financeResult.highestScore()).isEqualTo(0.95);

        // 確認預設策略完全不受影響
        InspectionGottenResult defaultAfter = inspect(null, text);
        assertThat(defaultAfter.action()).isEqualTo(DispositionAction.AUDIT);
        assertThat(defaultAfter.highestScore()).isEqualTo(0.6);
    }

    /**
     * Feature: 策略覆寫上下文關鍵字語意（空陣列沿用全域預設 vs 非空清單取代）
     * Scenario: 空關鍵字清單覆寫僅調整分數並沿用全域關鍵字；非空清單則以策略自訂詞取代全域關鍵字
     *   Given 一套新建策略與含全域關鍵字「統編」及含自訂關鍵字「報銷單」的兩段統編文本
     *   When 先以空 contextKeywords 覆寫分數，再以 ["報銷單"] 覆寫
     *   Then 空清單時「統編」仍觸發上下文加權；非空清單時「報銷單」觸發加權而「統編」不再加權
     */
    @Test
    void shouldFallbackToGlobalKeywordsWhenEmptyAndReplaceWhenNonEmpty() {
        PolicyGottenResult customPolicy = createCustomPolicy("keyword-semantics-policy");
        String withGlobalKeyword = "客戶統編 24536806 請查收";
        String withCustomKeyword = "報銷單 24536806 請查收";

        // 1. contextKeywords 為空清單 → 沿用全域預設關鍵字（含「統編」），僅覆寫分數為 0.25 + 0.25 + 0.45 = 0.95
        upsertPolicyRuleUseCase.execute(new UpsertPolicyRuleCommand(
                customPolicy.policyId(),
                SensitivityType.TW_UNIFIED_BUSINESS_NO,
                true,
                0.25,
                0.25,
                0.45,
                List.of()
        ));

        InspectionGottenResult fallbackHit = inspect(customPolicy.policyId(), withGlobalKeyword);
        assertThat(fallbackHit.highestScore()).isEqualTo(0.95);
        assertThat(fallbackHit.action()).isEqualTo(DispositionAction.BLOCK);

        // 2. contextKeywords 非空（["報銷單"]）→ 取代全域預設，僅「報銷單」觸發加分，「統編」不觸發加分
        upsertPolicyRuleUseCase.execute(new UpsertPolicyRuleCommand(
                customPolicy.policyId(),
                SensitivityType.TW_UNIFIED_BUSINESS_NO,
                true,
                0.25,
                0.25,
                0.45,
                List.of("報銷單")
        ));

        InspectionGottenResult customHit = inspect(customPolicy.policyId(), withCustomKeyword);
        assertThat(customHit.highestScore()).isEqualTo(0.95);
        assertThat(customHit.action()).isEqualTo(DispositionAction.BLOCK);

        InspectionGottenResult globalWordNoLongerBoosted = inspect(customPolicy.policyId(), withGlobalKeyword);
        assertThat(globalWordNoLongerBoosted.highestScore()).isEqualTo(0.5);
        assertThat(globalWordNoLongerBoosted.action()).isEqualTo(DispositionAction.AUDIT);
    }

    /**
     * Feature: 策略覆寫單項停用與刪除還原全域預設
     * Scenario: 將策略下之 EMAIL 覆寫設為停用應立即略過放行；刪除覆寫後應立即恢復全域預設遮罩
     *   Given 一套啟用 EMAIL 偵測的新建策略與含 Email 地址之文本
     *   When 將該策略的 EMAIL 覆寫設為 enabled = false，再呼叫 DeletePolicyRuleUseCase 移除覆寫
     *   Then 停用期間回傳 ALLOW；刪除覆寫後立即恢復為全域預設 MASK (0.70)
     */
    @Test
    void shouldSkipTypeWhenOverrideDisabledAndRestoreGlobalDefaultsAfterDelete() {
        PolicyGottenResult customPolicy = createCustomPolicy("email-toggle-policy");
        String emailText = "聯絡方式 alice.chen@example.com 請確認";

        // 停用 EMAIL 覆寫
        upsertPolicyRuleUseCase.execute(new UpsertPolicyRuleCommand(
                customPolicy.policyId(),
                SensitivityType.EMAIL,
                false,
                0.55,
                0.15,
                0.20,
                List.of()
        ));

        PolicyRuleOverrideSearchedView listed = listPolicyRuleUseCase.execute(
                new ListPolicyRuleQuery(customPolicy.policyId()));
        assertThat(listed.totalCount()).isEqualTo(1);
        assertThat(listed.items().get(0).enabled()).isFalse();

        InspectionGottenResult skipped = inspect(customPolicy.policyId(), emailText);
        assertThat(skipped.action()).isEqualTo(DispositionAction.ALLOW);
        assertThat(skipped.findings()).isEmpty();

        // 刪除覆寫 → 立即恢復全域預設分數 (0.55 + 0.15 = 0.70 → MASK)
        deletePolicyRuleUseCase.execute(new DeletePolicyRuleCommand(
                customPolicy.policyId(),
                SensitivityType.EMAIL
        ));

        PolicyRuleOverrideSearchedView afterDelete = listPolicyRuleUseCase.execute(
                new ListPolicyRuleQuery(customPolicy.policyId()));
        assertThat(afterDelete.totalCount()).isZero();

        InspectionGottenResult restored = inspect(customPolicy.policyId(), emailText);
        assertThat(restored.action()).isEqualTo(DispositionAction.MASK);
        assertThat(restored.highestScore()).isEqualTo(0.7);
    }

    /**
     * Feature: 策略規則覆寫例外防護
     * Scenario: 針對不存在的策略或不存在的覆寫項目操作應拋出對應業務例外
     *   Given 不存在的策略識別碼與尚未設定覆寫的機敏大類
     *   When 呼叫 Upsert、List 與 Delete UseCase
     *   Then 分別拋出 PolicyNotFoundException 與 PolicyRuleNotFoundException
     */
    @Test
    void shouldThrowExceptionsWhenPolicyOrOverrideDoesNotExist() {
        PolicyId missingPolicy = new PolicyId("policy-missing-xyz");

        assertThatThrownBy(() -> upsertPolicyRuleUseCase.execute(new UpsertPolicyRuleCommand(
                missingPolicy, SensitivityType.EMAIL, true, 0.5, 0.2, 0.1, List.of())))
                .isInstanceOf(PolicyNotFoundException.class);

        assertThatThrownBy(() -> listPolicyRuleUseCase.execute(new ListPolicyRuleQuery(missingPolicy)))
                .isInstanceOf(PolicyNotFoundException.class);

        PolicyGottenResult customPolicy = createCustomPolicy("empty-override-policy");
        assertThatThrownBy(() -> deletePolicyRuleUseCase.execute(
                new DeletePolicyRuleCommand(customPolicy.policyId(), SensitivityType.INTERNAL_IP)))
                .isInstanceOf(PolicyRuleNotFoundException.class);
    }

    private PolicyGottenResult createCustomPolicy(String name) {
        return createPolicyUseCase.execute(new CreatePolicyCommand(
                name,
                "策略級覆寫整合測試策略",
                true,
                Set.of(
                        SensitivityType.TW_UNIFIED_BUSINESS_NO,
                        SensitivityType.EMAIL,
                        SensitivityType.TW_NATIONAL_ID
                ),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ));
    }

    private InspectionGottenResult inspect(PolicyId policyId, String text) {
        return inspectTextUseCase.execute(new InspectTextCommand(
                policyId,
                ContentChannel.TEXT,
                text,
                false,
                "trace-override-test"
        ));
    }
}
