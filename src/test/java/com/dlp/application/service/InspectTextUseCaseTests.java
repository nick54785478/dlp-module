package com.dlp.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.port.in.CreatePolicyUseCase;
import com.dlp.application.port.in.InspectTextUseCase;
import com.dlp.application.shared.command.CreatePolicyCommand;
import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.dto.InspectionGottenResult;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.config.config.DlpDefaultPolicyConfig;
import com.dlp.config.init.DlpSampleDataInitializer;
import com.dlp.config.properties.DlpEdmProperties;
import com.dlp.infrastructure.engine.detection.edm.BloomFilterEdmEngine;
import com.dlp.infrastructure.persistence.audit.entity.InspectionAuditEntity;
import com.dlp.infrastructure.persistence.audit.repository.InspectionAuditJpaRepository;
import com.dlp.infrastructure.persistence.finding.entity.InspectionFindingEntity;
import com.dlp.infrastructure.persistence.finding.repository.InspectionFindingJpaRepository;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * {@link InspectTextUseCase} 端對端整合測試（P0 MVP 完整閉環驗證）。
 * <p>
 * 驗證純文字掃描在預設策略與自訂策略下的 ALLOW、AUDIT、MASK、BLOCK 四大處置分支，
 * 並驗證去敏稽核紀錄正確寫入 H2 且完全遵守零明文落盤原則。
 */
@SpringBootTest
class InspectTextUseCaseTests {

    @Autowired
    private InspectTextUseCase inspectTextUseCase;

    @Autowired
    private CreatePolicyUseCase createPolicyUseCase;

    @Autowired
    private InspectionAuditJpaRepository inspectionAuditJpaRepository;

    @Autowired
    private InspectionFindingJpaRepository inspectionFindingJpaRepository;

    @Autowired
    private PolicyJpaRepository policyJpaRepository;

    @Autowired
    private BloomFilterEdmEngine bloomFilterEdmEngine;

    @Autowired
    private DlpEdmProperties dlpEdmProperties;

    @BeforeEach
    void setUp() {
        inspectionFindingJpaRepository.deleteAll();
        inspectionAuditJpaRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        bloomFilterEdmEngine.reload(
                dlpEdmProperties.getPrehashedFingerprints(),
                dlpEdmProperties.getSeedValues()
        );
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
     * Feature: 純文字掃描正常放行（ALLOW）
     * Scenario: 當文本不含任何機敏資料時應直接放行且不產生稽核告警落盤
     *   Given 一段不含個資或憑證的普通業務通知文字
     *   When 呼叫 InspectTextUseCase 使用預設策略執行掃描
     *   Then 處置動作為 ALLOW、原文完整保留且稽核資料表無新增告警紀錄
     */
    @Test
    void shouldAllowCleanTextWithoutRecordingAudit() {
        String cleanText = "明天下午兩點在會議室討論第三季產品路線圖。";

        InspectionGottenResult result = inspectTextUseCase.execute(new InspectTextCommand(
                null,
                ContentChannel.TEXT,
                cleanText,
                false,
                "trace-clean-001"
        ));

        assertThat(result.action()).isEqualTo(DispositionAction.ALLOW);
        assertThat(result.highestScore()).isEqualTo(0.0);
        assertThat(result.findings()).isEmpty();
        assertThat(result.processedContent()).isEqualTo(cleanText);
        assertThat(inspectionAuditJpaRepository.findByTraceId("trace-clean-001")).isEmpty();
    }

    /**
     * Feature: 純文字掃描中低風險告警（AUDIT）
     * Scenario: 當文本僅含無上下文關鍵字之合法統編（分數 0.6 落於 AUDIT 區間）時僅紀錄稽核不改原文
     *   Given 一段包含合法 8 碼統編但無「統編／發票」等上下文關鍵字之文字
     *   When 呼叫 InspectTextUseCase 使用預設策略（0.4 / 0.7 / 0.9）掃描
     *   Then 處置動作為 AUDIT、原文保持不變，且 H2 寫入去敏稽核與明細紀錄
     */
    @Test
    void shouldAuditMediumConfidenceFindingAndKeepOriginalContent() {
        String text = "單據號碼 24536806 已入帳";

        InspectionGottenResult result = inspectTextUseCase.execute(new InspectTextCommand(
                null,
                ContentChannel.API_PAYLOAD,
                text,
                false,
                "trace-audit-001"
        ));

        assertThat(result.action()).isEqualTo(DispositionAction.AUDIT);
        assertThat(result.highestScore()).isEqualTo(0.6);
        assertThat(result.processedContent()).isEqualTo(text);

        List<InspectionAuditEntity> audits = inspectionAuditJpaRepository.findByTraceId("trace-audit-001");
        assertThat(audits).hasSize(1);
        assertThat(audits.get(0).getDispositionAction()).isEqualTo("AUDIT");
    }

    /**
     * Feature: 純文字掃描遮罩處置（MASK）與零明文稽核原則
     * Scenario: 當文本含無上下文關鍵字之合法台灣身分證字號（分數 0.8 落於 MASK 區間）時應部分遮罩並落盤去敏稽核
     *   Given 一段包含合法台灣身分證字號但未出現上下文詞彙之文字
     *   When 呼叫 InspectTextUseCase 使用預設策略執行掃描
     *   Then 回傳處置動作為 MASK、文字內容遮罩為 A12****789，且 H2 稽核明細不含原始明文
     */
    @Test
    void shouldMaskSensitiveIdAndPersistZeroPlaintextAudit() {
        String text = "人員編號 A123456789 已核發通行證";

        InspectionGottenResult result = inspectTextUseCase.execute(new InspectTextCommand(
                null,
                ContentChannel.API_PAYLOAD,
                text,
                false,
                "trace-mask-001"
        ));

        assertThat(result.action()).isEqualTo(DispositionAction.MASK);
        assertThat(result.highestScore()).isEqualTo(0.8);
        assertThat(result.processedContent()).isEqualTo("人員編號 A12****789 已核發通行證");
        assertThat(result.processedContent()).doesNotContain("A123456789");

        List<InspectionFindingEntity> persistedFindings =
                inspectionFindingJpaRepository.findByInspectionId(result.inspectionId().value());
        assertThat(persistedFindings).hasSize(1);
        assertThat(persistedFindings.get(0).getMaskedSnippet()).doesNotContain("A123456789");
        assertThat(persistedFindings.get(0).getDetectorName()).isEqualTo("pattern-re2j");
    }

    /**
     * Feature: 純文字掃描高風險阻斷（BLOCK）
     * Scenario: 當文本同時命中合法身分證與「身分證字號」上下文（分數達 1.0）時應直接阻斷傳輸
     *   Given 一段含「身分證字號：A123456789」的高風險外洩文本
     *   When 呼叫 InspectTextUseCase 掃描
     *   Then 處置動作為 BLOCK、processedContent 為 null，且阻斷事件被完整紀錄於 H2 稽核表
     */
    @Test
    void shouldBlockHighRiskSensitiveTextAndRecordBlockedAudit() {
        String text = "請將客戶身分證字號：A123456789 寄至外部信箱";

        InspectionGottenResult result = inspectTextUseCase.execute(new InspectTextCommand(
                null,
                ContentChannel.AI_PROMPT,
                text,
                false,
                "trace-block-001"
        ));

        assertThat(result.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(result.highestScore()).isEqualTo(1.0);
        assertThat(result.processedContent()).isNull();

        List<InspectionAuditEntity> audits = inspectionAuditJpaRepository.findByTraceId("trace-block-001");
        assertThat(audits).hasSize(1);
        assertThat(audits.get(0).isBlocked()).isTrue();
    }

    /**
     * Feature: 指定不存在或停用之策略時之異常與安全分支
     * Scenario: 指定不存在策略應拋出 PolicyNotFoundException；指定停用策略應直接放行
     *   Given 一個不存在的策略識別碼，以及一個已停用的自訂策略
     *   When 分別帶入 InspectTextUseCase 執行掃描
     *   Then 不存在策略拋出 PolicyNotFoundException，停用策略則直接回傳 ALLOW
     */
    @Test
    void shouldThrowWhenPolicyNotFoundAndAllowWhenPolicyDisabled() {
        assertThatThrownBy(() -> inspectTextUseCase.execute(new InspectTextCommand(
                new PolicyId("policy-missing"),
                ContentChannel.TEXT,
                "身分證 A123456789",
                false,
                "trace-missing-001"
        ))).isInstanceOf(PolicyNotFoundException.class);

        PolicyGottenResult disabledPolicy = createPolicyUseCase.execute(new CreatePolicyCommand(
                "disabled-test-policy",
                "停用測試策略",
                false,
                Set.of(SensitivityType.TW_NATIONAL_ID),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.BLOCK,
                MaskingMode.FULL_REDACT
        ));

        InspectionGottenResult result = inspectTextUseCase.execute(new InspectTextCommand(
                disabledPolicy.policyId(),
                ContentChannel.TEXT,
                "身分證 A123456789",
                false,
                "trace-disabled-001"
        ));

        assertThat(result.action()).isEqualTo(DispositionAction.ALLOW);
        assertThat(result.findings()).isEmpty();
    }

    /**
     * Feature: 純文字掃描整合 Aho-Corasick 敏感詞典偵測（P1-6）
     * Scenario: 當策略啟用 CUSTOM_KEYWORD 時，一般機密詞應觸發遮罩、極機密標記應直接阻斷
     *   Given 一組啟用 CUSTOM_KEYWORD 之策略，以及分別含「僅供內部使用」與「極機密」的兩段文本
     *   When 呼叫 InspectTextUseCase 掃描
     *   Then 「僅供內部使用」（0.75）觸發 MASK，「極機密」（0.95）觸發 BLOCK 且偵測器皆標記為 dictionary-aho-corasick
     */
    @Test
    void shouldDetectCustomKeywordsViaAhoCorasickAdapter() {
        PolicyGottenResult dictPolicy = createPolicyUseCase.execute(new CreatePolicyCommand(
                "text-dictionary-policy",
                "純文字敏感詞典測試策略",
                true,
                Set.of(SensitivityType.CUSTOM_KEYWORD),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ));

        InspectionGottenResult maskedResult = inspectTextUseCase.execute(new InspectTextCommand(
                dictPolicy.policyId(),
                ContentChannel.TEXT,
                "本報表標註僅供內部使用，請妥善保存。",
                false,
                "trace-dict-mask-001"
        ));

        assertThat(maskedResult.action()).isEqualTo(DispositionAction.MASK);
        assertThat(maskedResult.highestScore()).isEqualTo(0.75);
        assertThat(maskedResult.processedContent()).doesNotContain("僅供內部使用");
        assertThat(maskedResult.findings().get(0).detectorName()).isEqualTo("dictionary-aho-corasick");

        InspectionGottenResult blockedResult = inspectTextUseCase.execute(new InspectTextCommand(
                dictPolicy.policyId(),
                ContentChannel.AI_PROMPT,
                "請摘要這份極機密併購草案。",
                false,
                "trace-dict-block-001"
        ));

        assertThat(blockedResult.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(blockedResult.highestScore()).isEqualTo(0.95);
        assertThat(blockedResult.processedContent()).isNull();
    }

    /**
     * Feature: 純文字掃描整合 L1 企業精準名單比對（P2-9 EDM）與跨引擎升級阻斷
     * Scenario: 無上下文身分證單獨僅達 MASK(0.80)，但若策略啟用 EXACT_DATA_MATCH 且該證號位於 VIP 名單中，應由 EDM(0.95) 主導升級為 BLOCK
     *   Given 已透過 BloomFilterEdmEngine 載入 VIP 身分證 A123456789 之雜湊指紋，以及一套啟用 TW_NATIONAL_ID 與 EXACT_DATA_MATCH 的策略
     *   When 分別以預設策略（未啟用 EDM）與啟用 EDM 之策略掃描「人員編號 A123456789 已核發」
     *   Then 預設策略回傳 MASK(0.80)，啟用 EDM 策略升級為 BLOCK(0.95) 且稽核明細同時留存 pattern-re2j 與 edm-bloom-filter 之零明文證據
     */
    @Test
    void shouldUpgradeMaskToBlockWhenExactDataMatchHitsVipList() {
        bloomFilterEdmEngine.reload(List.of(), List.of("A123456789"));

        String text = "人員編號 A123456789 已核發";
        InspectionGottenResult defaultResult = inspectTextUseCase.execute(new InspectTextCommand(
                null,
                ContentChannel.TEXT,
                text,
                false,
                "trace-edm-default-001"
        ));
        assertThat(defaultResult.action()).isEqualTo(DispositionAction.MASK);
        assertThat(defaultResult.highestScore()).isEqualTo(0.8);

        PolicyGottenResult edmPolicy = createPolicyUseCase.execute(new CreatePolicyCommand(
                "text-edm-vip-policy",
                "VIP 精準名單防護策略",
                true,
                Set.of(SensitivityType.TW_NATIONAL_ID, SensitivityType.EXACT_DATA_MATCH),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ));

        InspectionGottenResult edmResult = inspectTextUseCase.execute(new InspectTextCommand(
                edmPolicy.policyId(),
                ContentChannel.AI_PROMPT,
                text,
                false,
                "trace-edm-block-001"
        ));

        assertThat(edmResult.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(edmResult.highestScore()).isEqualTo(0.95);
        assertThat(edmResult.processedContent()).isNull();

        List<InspectionFindingEntity> persisted =
                inspectionFindingJpaRepository.findByInspectionId(edmResult.inspectionId().value());
        assertThat(persisted).hasSize(2);
        assertThat(persisted).extracting(InspectionFindingEntity::getDetectorName)
                .containsExactlyInAnyOrder("pattern-re2j", "edm-bloom-filter");
        assertThat(persisted).allSatisfy(f -> assertThat(f.getMaskedSnippet()).doesNotContain("A123456789"));
    }
}
