package com.dlp.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.port.in.CreatePolicyUseCase;
import com.dlp.application.port.in.InspectDocumentUseCase;
import com.dlp.application.shared.command.CreatePolicyCommand;
import com.dlp.application.shared.command.InspectDocumentCommand;
import com.dlp.application.shared.dto.InspectionGottenResult;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.exception.DocumentExtractionException;
import com.dlp.application.shared.exception.DocumentExtractionException.Reason;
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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * {@link InspectDocumentUseCase} 端對端整合測試（P1-7 檔案擷取與掃描閉環驗證）。
 * <p>
 * 驗證純文字文件放行、偽裝副檔名 ZIP 檔之真實 MIME 偵測與阻斷、
 * Aho-Corasick 敏感詞典聯動、停用策略短路、空檔與查無策略例外分支。
 */
@SpringBootTest
class InspectDocumentUseCaseTests {

    @Autowired
    private InspectDocumentUseCase inspectDocumentUseCase;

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
     * Feature: 文件檔案掃描正常放行（ALLOW）
     * Scenario: 上傳無任何機敏資料的純文字文件應辨識為 text/plain 並放行且不寫入稽核表
     *   Given 一份不含個資或憑證的會議紀錄純文字位元組
     *   When 呼叫 InspectDocumentUseCase 執行掃描
     *   Then 回傳 ALLOW、detectedMimeType 為 text/plain 且稽核資料表無新增紀錄
     */
    @Test
    void shouldAllowCleanDocumentAndDetectTrueTextMimeType() {
        byte[] content = "季度專案進度會議紀錄：所有里程碑均按計畫推進。".getBytes(StandardCharsets.UTF_8);

        InspectionGottenResult result = inspectDocumentUseCase.execute(new InspectDocumentCommand(
                null,
                ContentChannel.DOCUMENT,
                "meeting-notes.txt",
                content,
                false,
                "doc-clean-001"
        ));

        assertThat(result.action()).isEqualTo(DispositionAction.ALLOW);
        assertThat(result.detectedMimeType()).isEqualTo("text/plain");
        assertThat(result.findings()).isEmpty();
        assertThat(inspectionAuditJpaRepository.findByTraceId("doc-clean-001")).isEmpty();
    }

    /**
     * Feature: 偽裝副檔名壓縮檔偵測與零明文阻斷稽核
     * Scenario: 將內含客戶身分證字號之 ZIP 壓縮檔改名為 innocent.png 上傳時，應識破真實 MIME 並直接阻斷
     *   Given 一份內部含「身分證字號：A123456789」文字檔且檔名偽裝為 innocent.png 的 ZIP 壓縮檔
     *   When 呼叫 InspectDocumentUseCase 執行掃描
     *   Then 辨識出真實 MIME 為 application/zip、處置動作為 BLOCK、processedContent 為 null，且 H2 稽核表紀錄真實 MIME 與去敏明細
     */
    @Test
    void shouldDetectDisguisedZipArchiveBlockSensitiveContentAndPersistZeroPlaintextAudit() throws IOException {
        byte[] disguisedZip = createZip("export/customers.txt", "客戶身分證字號：A123456789，請勿外傳");

        InspectionGottenResult result = inspectDocumentUseCase.execute(new InspectDocumentCommand(
                null,
                ContentChannel.DOCUMENT,
                "innocent.png",
                disguisedZip,
                false,
                "doc-zip-block-001"
        ));

        assertThat(result.detectedMimeType()).isEqualTo("application/zip");
        assertThat(result.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(result.highestScore()).isEqualTo(1.0);
        assertThat(result.processedContent()).isNull();

        List<InspectionAuditEntity> audits = inspectionAuditJpaRepository.findByTraceId("doc-zip-block-001");
        assertThat(audits).hasSize(1);
        assertThat(audits.get(0).getDetectedMimeType()).isEqualTo("application/zip");
        assertThat(audits.get(0).isBlocked()).isTrue();

        List<InspectionFindingEntity> findings =
                inspectionFindingJpaRepository.findByInspectionId(result.inspectionId().value());
        assertThat(findings).isNotEmpty();
        assertThat(findings).allSatisfy(f -> assertThat(f.getMaskedSnippet()).doesNotContain("A123456789"));
    }

    /**
     * Feature: 文件掃描結合 L1 敏感詞典（Aho-Corasick）攔截
     * Scenario: 套用啟用 CUSTOM_KEYWORD 之策略掃描含「極機密」字樣的文件時應觸發阻斷
     *   Given 一組啟用 CUSTOM_KEYWORD 的自訂策略與一份含「極機密」機密等級標記的文件
     *   When 呼叫 InspectDocumentUseCase 執行掃描
     *   Then 命中 dictionary-aho-corasick 偵測器、信心分數為 0.95 並執行 BLOCK
     */
    @Test
    void shouldBlockDocumentContainingHighRiskDictionaryKeyword() {
        PolicyGottenResult dictPolicy = createPolicyUseCase.execute(new CreatePolicyCommand(
                "doc-dictionary-policy",
                "文件敏感詞典防護策略",
                true,
                Set.of(SensitivityType.CUSTOM_KEYWORD),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ));

        byte[] content = "本設計藍圖屬極機密文件，嚴禁攜出內網。".getBytes(StandardCharsets.UTF_8);
        InspectionGottenResult result = inspectDocumentUseCase.execute(new InspectDocumentCommand(
                dictPolicy.policyId(),
                ContentChannel.DOCUMENT,
                "blueprint.txt",
                content,
                false,
                "doc-dict-block-001"
        ));

        assertThat(result.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(result.highestScore()).isEqualTo(0.95);
        assertThat(result.findings()).hasSize(1);
        assertThat(result.findings().get(0).detectorName()).isEqualTo("dictionary-aho-corasick");
    }

    /**
     * Feature: 文件掃描異常與停用策略短路分支
     * Scenario: 空檔案拋出 EMPTY_DOCUMENT、不存在策略拋出 PolicyNotFoundException、停用策略直接放行
     *   Given 空位元組、無效策略 ID 以及停用狀態的策略
     *   When 分別帶入 InspectDocumentUseCase 執行掃描
     *   Then 各自觸發預期例外或快速回傳 ALLOW
     */
    @Test
    void shouldHandleEmptyDocumentMissingPolicyAndDisabledPolicy() {
        assertThatThrownBy(() -> inspectDocumentUseCase.execute(new InspectDocumentCommand(
                null, ContentChannel.DOCUMENT, "empty.txt", new byte[0], false, "doc-empty-001"
        )))
                .isInstanceOf(DocumentExtractionException.class)
                .extracting(ex -> ((DocumentExtractionException) ex).getReason())
                .isEqualTo(Reason.EMPTY_DOCUMENT);

        byte[] sampleBytes = "身分證字號：A123456789".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> inspectDocumentUseCase.execute(new InspectDocumentCommand(
                new PolicyId("policy-not-found"), ContentChannel.DOCUMENT, "a.txt", sampleBytes, false, "doc-missing-001"
        ))).isInstanceOf(PolicyNotFoundException.class);

        PolicyGottenResult disabledPolicy = createPolicyUseCase.execute(new CreatePolicyCommand(
                "doc-disabled-policy",
                "停用文件策略",
                false,
                Set.of(SensitivityType.TW_NATIONAL_ID),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.BLOCK,
                MaskingMode.FULL_REDACT
        ));

        InspectionGottenResult allowed = inspectDocumentUseCase.execute(new InspectDocumentCommand(
                disabledPolicy.policyId(), ContentChannel.DOCUMENT, "a.txt", sampleBytes, false, "doc-disabled-001"
        ));
        assertThat(allowed.action()).isEqualTo(DispositionAction.ALLOW);
        assertThat(allowed.findings()).isEmpty();
    }

    /**
     * Feature: 測試範本集端對端驗證（doc/04-testing/templates）
     * Scenario: 驗證 11 份檔案 DLP 測試範本在預設策略與詞典策略下皆回傳文件所載之真實 MIME、處置動作與安全防護錯誤碼
     *   Given doc/04-testing/templates 目錄下已建立 11 份涵蓋 TXT、CSV、HTML、PDF、ZIP、假副檔名與安全防護之範本檔
     *   When 依序將各範本送入 InspectDocumentUseCase 執行掃描
     *   Then 每份範本之偵測 MIME、處置動作、分數與安全防護例外皆與範本說明文件完全一致
     */
    @Test
    void shouldMatchDocumentedOutcomesForAllTemplateFiles() throws IOException {
        Path templatesDir = Path.of("doc", "04-testing", "templates");

        InspectionGottenResult r01 = inspectTemplate(templatesDir, "01-clean-meeting-notes.txt", null);
        assertThat(r01.detectedMimeType()).isEqualTo("text/plain");
        assertThat(r01.action()).isEqualTo(DispositionAction.ALLOW);

        InspectionGottenResult r02 = inspectTemplate(templatesDir, "02-audit-ubn-only.txt", null);
        assertThat(r02.detectedMimeType()).isEqualTo("text/plain");
        assertThat(r02.action()).isEqualTo(DispositionAction.AUDIT);
        assertThat(r02.highestScore()).isEqualTo(0.6);

        InspectionGottenResult r03 = inspectTemplate(templatesDir, "03-mask-pii-no-context.csv", null);
        assertThat(r03.action()).isEqualTo(DispositionAction.MASK);
        assertThat(r03.highestScore()).isEqualTo(0.8);

        InspectionGottenResult r04 = inspectTemplate(templatesDir, "04-block-pii-with-context.html", null);
        assertThat(r04.detectedMimeType()).isEqualTo("text/html");
        assertThat(r04.action()).isEqualTo(DispositionAction.BLOCK);

        InspectionGottenResult r05 = inspectTemplate(templatesDir, "05-false-positive-dummy.txt", null);
        assertThat(r05.action()).isEqualTo(DispositionAction.ALLOW);
        assertThat(r05.findings()).isEmpty();

        InspectionGottenResult r06Default = inspectTemplate(templatesDir, "06-dictionary-keywords.txt", null);
        assertThat(r06Default.action()).isEqualTo(DispositionAction.AUDIT);

        PolicyGottenResult dictPolicy = createPolicyUseCase.execute(new CreatePolicyCommand(
                "tpl-dict-policy",
                "範本詞典驗證策略",
                true,
                Set.of(SensitivityType.CUSTOM_KEYWORD, SensitivityType.TW_UNIFIED_BUSINESS_NO),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ));
        InspectionGottenResult r06Dict = inspectTemplate(templatesDir, "06-dictionary-keywords.txt", dictPolicy.policyId());
        assertThat(r06Dict.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(r06Dict.highestScore()).isEqualTo(0.95);

        InspectionGottenResult r07 = inspectTemplate(templatesDir, "07-valid-archive.zip", null);
        assertThat(r07.detectedMimeType()).isEqualTo("application/zip");
        assertThat(r07.action()).isEqualTo(DispositionAction.MASK);

        InspectionGottenResult r08 = inspectTemplate(templatesDir, "08-fake-extension-zip.jpg", null);
        assertThat(r08.detectedMimeType()).isEqualTo("application/zip");
        assertThat(r08.action()).isEqualTo(DispositionAction.BLOCK);

        assertThatThrownBy(() -> inspectTemplate(templatesDir, "09-deep-nested-archive.zip", null))
                .isInstanceOf(DocumentExtractionException.class)
                .extracting(ex -> ((DocumentExtractionException) ex).getReason())
                .isEqualTo(Reason.MAX_NESTING_DEPTH_EXCEEDED);

        assertThatThrownBy(() -> inspectTemplate(templatesDir, "10-simulated-zip-bomb.zip", null))
                .isInstanceOf(DocumentExtractionException.class)
                .extracting(ex -> ((DocumentExtractionException) ex).getReason())
                .isEqualTo(Reason.ZIP_BOMB_DETECTED);

        InspectionGottenResult r11 = inspectTemplate(templatesDir, "11-sample-report.pdf", null);
        assertThat(r11.detectedMimeType()).isEqualTo("application/pdf");
        assertThat(r11.action()).isEqualTo(DispositionAction.BLOCK);
    }

    /**
     * Feature: 文件檔案掃描整合 L1 企業精準名單比對（P2-9 EDM）
     * Scenario: 上傳內含企業專屬 VIP 客編之純文字檔案時，啟用 EXACT_DATA_MATCH 之策略應即時阻斷並落盤去敏證據
     *   Given EDM 指紋庫已載入企業專屬客編 VIP-2026-88991 且建立啟用 EXACT_DATA_MATCH 之策略
     *   When 透過 InspectDocumentUseCase 掃描內含 VIP-2026-88991 之匯出報表檔案
     *   Then 處置動作為 BLOCK、分數為 0.95、偵測器為 edm-bloom-filter 且明細不含明文客編
     */
    @Test
    void shouldBlockDocumentContainingExactDataMatchVipCode() {
        bloomFilterEdmEngine.reload(List.of(), List.of("VIP-2026-88991"));

        PolicyGottenResult edmPolicy = createPolicyUseCase.execute(new CreatePolicyCommand(
                "doc-edm-vip-policy",
                "文件 VIP 精準名單防護策略",
                true,
                Set.of(SensitivityType.EXACT_DATA_MATCH),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ));

        byte[] content = "seq,vip_code,note\n1,VIP-2026-88991,Q4-export".getBytes(StandardCharsets.UTF_8);
        InspectionGottenResult result = inspectDocumentUseCase.execute(new InspectDocumentCommand(
                edmPolicy.policyId(),
                ContentChannel.DOCUMENT,
                "vip-export.csv",
                content,
                false,
                "doc-edm-block-001"
        ));

        assertThat(result.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(result.highestScore()).isEqualTo(0.95);
        assertThat(result.processedContent()).isNull();
        assertThat(result.findings()).hasSize(1);
        assertThat(result.findings().get(0).detectorName()).isEqualTo("edm-bloom-filter");
        assertThat(result.findings().get(0).maskedSnippet()).doesNotContain("VIP-2026-88991");
    }

    private InspectionGottenResult inspectTemplate(Path dir, String fileName, PolicyId policyId) throws IOException {
        byte[] bytes = Files.readAllBytes(dir.resolve(fileName));
        return inspectDocumentUseCase.execute(new InspectDocumentCommand(
                policyId,
                ContentChannel.DOCUMENT,
                fileName,
                bytes,
                false,
                "tpl-" + fileName
        ));
    }

    private static byte[] createZip(String entryName, String text) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry(entryName));
            zos.write(text.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return baos.toByteArray();
    }
}
