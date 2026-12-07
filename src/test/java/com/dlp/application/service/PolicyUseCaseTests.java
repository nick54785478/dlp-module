package com.dlp.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.port.in.CreatePolicyUseCase;
import com.dlp.application.port.in.GetPolicyUseCase;
import com.dlp.application.port.in.ListPolicyUseCase;
import com.dlp.application.port.in.UpdatePolicyUseCase;
import com.dlp.application.shared.command.CreatePolicyCommand;
import com.dlp.application.shared.command.UpdatePolicyCommand;
import com.dlp.application.shared.dto.PolicyCreatedResult;
import com.dlp.application.shared.dto.PolicyUpdatedResult;
import com.dlp.application.shared.exception.DuplicatePolicyNameException;
import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.query.GetPolicyQuery;
import com.dlp.application.shared.query.ListPolicyQuery;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.view.PolicyGottenView;
import com.dlp.application.shared.view.PolicySearchedView;
import com.dlp.config.config.DlpDefaultPolicyConfig;
import com.dlp.config.init.DlpSampleDataInitializer;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 防護策略 4 個 UseCase（Create / Update / Get / List）整合測試。
 * <p>
 * 驗證預設策略啟動初始化、策略新增／更新／單筆查詢／條件檢索正常流程，
 * 以及重複策略名稱與查無策略之異常分支處理。
 */
@SpringBootTest
class PolicyUseCaseTests {

    @Autowired
    private CreatePolicyUseCase createPolicyUseCase;

    @Autowired
    private UpdatePolicyUseCase updatePolicyUseCase;

    @Autowired
    private GetPolicyUseCase getPolicyUseCase;

    @Autowired
    private ListPolicyUseCase listPolicyUseCase;

    @Autowired
    private PolicyJpaRepository policyJpaRepository;

    @AfterEach
    void tearDown() {
        Set<String> seededIds = Set.of(
                DlpDefaultPolicyConfig.DEFAULT_POLICY_ID,
                DlpSampleDataInitializer.AI_STRICT_POLICY_ID,
                DlpSampleDataInitializer.INTERNAL_AUDIT_POLICY_ID
        );
        policyJpaRepository.findAll().stream()
                .filter(p -> !seededIds.contains(p.getPolicyId()))
                .forEach(p -> policyJpaRepository.deleteById(p.getPolicyId()));
    }

    /**
     * Feature: DLP 防護策略建立、查詢、檢索與更新完整流程
     * Scenario: 建立新策略後查詢單筆視圖、以關鍵字檢索清單並成功更新策略設定
     *   Given 系統已自動初始化預設台灣防護策略
     *   When 依序呼叫 CreatePolicyUseCase、GetPolicyUseCase、ListPolicyUseCase 與 UpdatePolicyUseCase
     *   Then 各 UseCase 皆回傳正確的 DTO／View 投影結果並正確持久化至 H2
     */
    @Test
    void shouldCreateGetListAndUpdatePolicySuccessfully() {
        PolicyCreatedResult created = createPolicyUseCase.execute(new CreatePolicyCommand(
                "strict-llm-guard",
                "LLM 提示詞嚴格防護策略",
                true,
                Set.of(SensitivityType.TW_NATIONAL_ID, SensitivityType.API_KEY),
                new RiskThreshold(0.3, 0.6, 0.85),
                DispositionAction.MASK,
                MaskingMode.FULL_REDACT
        ));

        PolicyGottenView fetched = getPolicyUseCase.execute(new GetPolicyQuery(created.policyId()));
        assertThat(fetched.name()).isEqualTo("strict-llm-guard");
        assertThat(fetched.maskingMode()).isEqualTo(MaskingMode.FULL_REDACT);
        assertThat(fetched.blockThreshold()).isEqualTo(0.85);

        PolicySearchedView searched = listPolicyUseCase.execute(new ListPolicyQuery(true, "LLM"));
        assertThat(searched.totalCount()).isEqualTo(1);
        assertThat(searched.items().get(0).policyId()).isEqualTo(created.policyId().value());

        PolicyUpdatedResult updated = updatePolicyUseCase.execute(new UpdatePolicyCommand(
                created.policyId(),
                "strict-llm-guard-v2",
                "更新後之 LLM 防護策略",
                false,
                Set.of(SensitivityType.API_KEY, SensitivityType.PRIVATE_KEY),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.BLOCK,
                MaskingMode.ONE_WAY_HASH
        ));

        assertThat(updated.name()).isEqualTo("strict-llm-guard-v2");
        assertThat(updated.enabled()).isFalse();
        assertThat(updated.enabledTypes()).containsExactlyInAnyOrder(
                SensitivityType.API_KEY, SensitivityType.PRIVATE_KEY);
    }

    /**
     * Feature: 防護策略異常與邊界檢核
     * Scenario: 建立重複名稱策略或查詢／更新不存在之策略時應拋出對應業務例外
     *   Given 系統已存在預設策略 default-tw-dlp
     *   When 嘗試建立同名策略，或查詢與更新不存在之策略識別碼
     *   Then 應分別拋出 DuplicatePolicyNameException 與 PolicyNotFoundException
     */
    @Test
    void shouldThrowDomainExceptionsForDuplicateNameAndMissingPolicy() {
        assertThatThrownBy(() -> createPolicyUseCase.execute(new CreatePolicyCommand(
                DlpDefaultPolicyConfig.DEFAULT_POLICY_NAME,
                "重複名稱測試",
                true,
                Set.of(SensitivityType.EMAIL),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ))).isInstanceOf(DuplicatePolicyNameException.class);

        PolicyId missingId = new PolicyId("policy-non-existent");
        assertThatThrownBy(() -> getPolicyUseCase.execute(new GetPolicyQuery(missingId)))
                .isInstanceOf(PolicyNotFoundException.class);

        assertThatThrownBy(() -> updatePolicyUseCase.execute(new UpdatePolicyCommand(
                missingId,
                "any-name",
                "desc",
                true,
                Set.of(SensitivityType.EMAIL),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ))).isInstanceOf(PolicyNotFoundException.class);
    }
}
