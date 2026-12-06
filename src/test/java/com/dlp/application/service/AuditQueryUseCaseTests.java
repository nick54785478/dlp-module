package com.dlp.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.port.in.CreatePolicyUseCase;
import com.dlp.application.port.in.GetAuditStatisticsUseCase;
import com.dlp.application.port.in.GetAuditUseCase;
import com.dlp.application.port.in.InspectTextUseCase;
import com.dlp.application.port.in.ListAuditUseCase;
import com.dlp.application.shared.command.CreatePolicyCommand;
import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.dto.InspectionGottenResult;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.exception.AuditNotFoundException;
import com.dlp.application.shared.query.GetAuditQuery;
import com.dlp.application.shared.query.GetAuditStatisticsQuery;
import com.dlp.application.shared.query.ListAuditQuery;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.InspectionId;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.view.AuditGottenView;
import com.dlp.application.shared.view.AuditSearchedView;
import com.dlp.application.shared.view.AuditStatisticsGottenView;
import com.dlp.config.config.DlpDefaultPolicyConfig;
import com.dlp.config.init.DlpSampleDataInitializer;
import com.dlp.infrastructure.persistence.audit.repository.InspectionAuditJpaRepository;
import com.dlp.infrastructure.persistence.finding.repository.InspectionFindingJpaRepository;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 去敏稽核檢索與統計（{@link ListAuditUseCase}、{@link GetAuditUseCase}、
 * {@link GetAuditStatisticsUseCase}）BDD 整合測試（P3-13）。
 * <p>
 * 驗證複合條件分頁檢索、單筆去敏詳情與命中明細、零明文保證、多維度統計聚合與參數邊界檢核。
 */
@SpringBootTest
class AuditQueryUseCaseTests {

    private static final Set<String> SEEDED_POLICY_IDS = Set.of(
            DlpDefaultPolicyConfig.DEFAULT_POLICY_ID,
            DlpSampleDataInitializer.AI_STRICT_POLICY_ID,
            DlpSampleDataInitializer.INTERNAL_AUDIT_POLICY_ID
    );

    @Autowired
    private InspectTextUseCase inspectTextUseCase;

    @Autowired
    private CreatePolicyUseCase createPolicyUseCase;

    @Autowired
    private ListAuditUseCase listAuditUseCase;

    @Autowired
    private GetAuditUseCase getAuditUseCase;

    @Autowired
    private GetAuditStatisticsUseCase getAuditStatisticsUseCase;

    @Autowired
    private InspectionFindingJpaRepository findingJpaRepository;

    @Autowired
    private InspectionAuditJpaRepository auditJpaRepository;

    @Autowired
    private PolicyJpaRepository policyJpaRepository;

    @BeforeEach
    void setUp() {
        findingJpaRepository.deleteAll();
        auditJpaRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        findingJpaRepository.deleteAll();
        auditJpaRepository.deleteAll();
        policyJpaRepository.findAll().stream()
                .filter(p -> !SEEDED_POLICY_IDS.contains(p.getPolicyId()))
                .forEach(p -> policyJpaRepository.deleteById(p.getPolicyId()));
    }

    /**
     * Feature: 去敏稽核紀錄複合條件分頁檢索與單筆詳情零明文驗證
     * Scenario: 執行多筆不同處置動作之掃描後，透過複合條件分頁檢索與單筆查詢皆能精準定位且零明文外洩
     *   Given 系統已執行 ALLOW、AUDIT、MASK 與 BLOCK 四次文字掃描
     *   When 呼叫 ListAuditUseCase 依 traceId、action、sensitivityType 與分頁檢索，並以 GetAuditUseCase 查單筆詳情
     *   Then ALLOW 不落盤、其餘 3 筆依條件精準過濾與分頁，單筆詳情含去敏 findings 且絕不含原始敏感明文
     */
    @Test
    void shouldSearchAuditsWithFiltersPaginationAndStrictZeroPlaintext() {
        // 1. ALLOW 事件不應寫入稽核表
        inspectTextUseCase.execute(new InspectTextCommand(
                null, ContentChannel.TEXT, "純業務會議紀錄，無敏感個資。", false, "audit-allow-01"));

        // 2. AUDIT 事件（無上下文統編 0.60）
        inspectTextUseCase.execute(new InspectTextCommand(
                null, ContentChannel.TEXT, "單據 24536806 確認", false, "audit-ubn-01"));

        // 3. MASK 事件（無上下文身分證 0.80）
        inspectTextUseCase.execute(new InspectTextCommand(
                null, ContentChannel.API_PAYLOAD, "員工編號 A123456789 登記完成", false, "audit-mask-01"));

        // 4. BLOCK 事件（具上下文身分證 + 統編）
        InspectionGottenResult blocked = inspectTextUseCase.execute(new InspectTextCommand(
                null, ContentChannel.AI_PROMPT, "客戶身分證字號 A123456789，統編 24536806", false, "audit-block-01"));

        // 全量分頁驗證（3 筆，每頁 2 筆 → 共 2 頁）
        AuditSearchedView page0 = listAuditUseCase.execute(
                new ListAuditQuery(null, null, null, null, null, null, null, 0, 2));
        assertThat(page0.totalCount()).isEqualTo(3);
        assertThat(page0.totalPages()).isEqualTo(2);
        assertThat(page0.items()).hasSize(2);
        // 清單查詢不含 findings 明細
        assertThat(page0.items()).allSatisfy(item -> assertThat(item.findings()).isEmpty());

        AuditSearchedView page1 = listAuditUseCase.execute(
                new ListAuditQuery(null, null, null, null, null, null, null, 1, 2));
        assertThat(page1.items()).hasSize(1);

        // 依 traceId 精準查詢
        AuditSearchedView byTrace = listAuditUseCase.execute(
                new ListAuditQuery("audit-mask-01", null, null, null, null, null, null, 0, 20));
        assertThat(byTrace.totalCount()).isEqualTo(1);
        assertThat(byTrace.items().get(0).action()).isEqualTo(DispositionAction.MASK);
        assertThat(byTrace.items().get(0).channel()).isEqualTo(ContentChannel.API_PAYLOAD);

        // 依 sensitivityType 篩選（TW_UNIFIED_BUSINESS_NO 應命中 audit-ubn-01 與 audit-block-01 共 2 筆）
        AuditSearchedView byType = listAuditUseCase.execute(
                new ListAuditQuery(null, null, null, null, SensitivityType.TW_UNIFIED_BUSINESS_NO, null, null, 0, 20));
        assertThat(byType.totalCount()).isEqualTo(2);

        // 單筆詳情查詢（含去敏明細）＋ 嚴格零明文驗證
        AuditGottenView detail = getAuditUseCase.execute(new GetAuditQuery(blocked.inspectionId()));
        assertThat(detail.inspectionId()).isEqualTo(blocked.inspectionId().value());
        assertThat(detail.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(detail.findingCount()).isEqualTo(2);
        assertThat(detail.findings()).hasSize(2);
        assertThat(detail.findings().get(0).startIndex())
                .isLessThan(detail.findings().get(1).startIndex());
        assertThat(detail.findings()).allSatisfy(finding -> {
            assertThat(finding.maskedSnippet()).doesNotContain("A123456789");
            assertThat(finding.maskedSnippet()).doesNotContain("24536806");
        });
    }

    /**
     * Feature: 去敏稽核多維度統計摘要聚合
     * Scenario: 橫跨 RE2/J 與 Aho-Corasick 多筆掃描事件後，統計 API 應正確回傳處置、管道、機敏分類與偵測器分佈
     *   Given 一套啟用結構化規則與敏感詞典的策略，執行 3 筆跨引擎與不同管道的掃描事件
     *   When 呼叫 GetAuditStatisticsUseCase 依全量、指定策略與未來空區間查詢統計摘要
     *   Then 各維度計數精準吻合，且無事件時間區間安全回傳全 0 統計摘要
     */
    @Test
    void shouldAggregateMultiDimensionalAuditStatisticsAccurately() {
        PolicyGottenResult dictPolicy = createPolicyUseCase.execute(new CreatePolicyCommand(
                "audit-stats-dict-policy",
                "統計聚合測試策略",
                true,
                Set.of(SensitivityType.TW_UNIFIED_BUSINESS_NO, SensitivityType.CUSTOM_KEYWORD),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ));

        Instant before = Instant.now().minusSeconds(1);

        // 事件 1（預設策略 / TEXT / AUDIT）：無上下文統編 1 筆
        inspectTextUseCase.execute(new InspectTextCommand(
                null, ContentChannel.TEXT, "單據 24536806 確認", false, "stats-01"));

        // 事件 2（自訂詞典策略 / AI_PROMPT / BLOCK）：統編 + 極機密（跨引擎 2 筆明細）
        inspectTextUseCase.execute(new InspectTextCommand(
                dictPolicy.policyId(), ContentChannel.AI_PROMPT, "單據 24536806 屬極機密資料", false, "stats-02"));

        // 事件 3（自訂詞典策略 / DOCUMENT / MASK）：僅供內部使用 1 筆
        inspectTextUseCase.execute(new InspectTextCommand(
                dictPolicy.policyId(), ContentChannel.DOCUMENT, "本報表僅供內部使用", false, "stats-03"));

        Instant after = Instant.now().plusSeconds(1);

        // 全量統計驗證
        AuditStatisticsGottenView totalStats = getAuditStatisticsUseCase.execute(
                new GetAuditStatisticsQuery(null, null, before, after));
        assertThat(totalStats.totalAuditCount()).isEqualTo(3);
        assertThat(totalStats.totalFindingCount()).isEqualTo(4);
        assertThat(totalStats.blockedCount()).isEqualTo(1);
        assertThat(totalStats.maskedCount()).isEqualTo(1);
        assertThat(totalStats.auditedCount()).isEqualTo(1);
        assertThat(totalStats.delegatedEncryptCount()).isZero();
        assertThat(totalStats.countByChannel())
                .containsEntry(ContentChannel.TEXT, 1L)
                .containsEntry(ContentChannel.AI_PROMPT, 1L)
                .containsEntry(ContentChannel.DOCUMENT, 1L);
        assertThat(totalStats.countBySensitivityType())
                .containsEntry(SensitivityType.TW_UNIFIED_BUSINESS_NO, 2L)
                .containsEntry(SensitivityType.CUSTOM_KEYWORD, 2L);
        assertThat(totalStats.countByDetector())
                .containsEntry("pattern-re2j", 2L)
                .containsEntry("dictionary-aho-corasick", 2L);

        // 依 policyId 篩選統計
        AuditStatisticsGottenView dictPolicyStats = getAuditStatisticsUseCase.execute(
                new GetAuditStatisticsQuery(dictPolicy.policyId(), null, before, after));
        assertThat(dictPolicyStats.totalAuditCount()).isEqualTo(2);
        assertThat(dictPolicyStats.totalFindingCount()).isEqualTo(3);
        assertThat(dictPolicyStats.blockedCount()).isEqualTo(1);
        assertThat(dictPolicyStats.maskedCount()).isEqualTo(1);

        // 未來空區間安全回傳全 0
        AuditStatisticsGottenView emptyStats = getAuditStatisticsUseCase.execute(
                new GetAuditStatisticsQuery(null, null, after.plusSeconds(60), after.plusSeconds(120)));
        assertThat(emptyStats.totalAuditCount()).isZero();
        assertThat(emptyStats.totalFindingCount()).isZero();
        assertThat(emptyStats.countByDetector()).isEmpty();
    }

    /**
     * Feature: 稽核查詢參數邊界與查無紀錄例外防護
     * Scenario: 查詢不存在之 inspectionId、非法時間區間或超出上限之分頁參數時應拋出對應業務例外
     *   Given 各種不合法的查詢參數或不存在的檢查識別碼
     *   When 呼叫 GetAuditUseCase、ListAuditUseCase 與 GetAuditStatisticsUseCase
     *   Then 分別拋出 AuditNotFoundException 與 IllegalArgumentException
     */
    @Test
    void shouldRejectInvalidQueryParametersAndMissingAuditId() {
        assertThatThrownBy(() -> getAuditUseCase.execute(new GetAuditQuery(new InspectionId("insp-does-not-exist"))))
                .isInstanceOf(AuditNotFoundException.class);

        Instant now = Instant.now();
        assertThatThrownBy(() -> listAuditUseCase.execute(
                new ListAuditQuery(null, null, null, null, null, now.plusSeconds(10), now, 0, 20)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("from must not be after to");

        assertThatThrownBy(() -> listAuditUseCase.execute(
                new ListAuditQuery(null, null, null, null, null, null, null, -1, 20)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> listAuditUseCase.execute(
                new ListAuditQuery(null, null, null, null, null, null, null, 0, 101)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> getAuditStatisticsUseCase.execute(
                new GetAuditStatisticsQuery(null, null, now.plusSeconds(10), now)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
