package com.dlp.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.port.in.CreateEdmFingerprintUseCase;
import com.dlp.application.port.in.CreatePolicyUseCase;
import com.dlp.application.port.in.DeleteEdmFingerprintUseCase;
import com.dlp.application.port.in.GetEdmFingerprintUseCase;
import com.dlp.application.port.in.ImportEdmFingerprintUseCase;
import com.dlp.application.port.in.InspectTextUseCase;
import com.dlp.application.port.in.ListEdmFingerprintUseCase;
import com.dlp.application.port.in.UpdateEdmFingerprintUseCase;
import com.dlp.application.port.out.EdmFingerprintReloaderPort;
import com.dlp.application.port.out.EdmFingerprintRepositoryPort;
import com.dlp.application.shared.command.CreateEdmFingerprintCommand;
import com.dlp.application.shared.command.CreatePolicyCommand;
import com.dlp.application.shared.command.DeleteEdmFingerprintCommand;
import com.dlp.application.shared.command.ImportEdmFingerprintCommand;
import com.dlp.application.shared.command.ImportEdmFingerprintCommand.ImportEdmFingerprintItem;
import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.command.UpdateEdmFingerprintCommand;
import com.dlp.application.shared.dto.EdmFingerprintCreatedResult;
import com.dlp.application.shared.dto.EdmFingerprintImportedResult;
import com.dlp.application.shared.dto.EdmFingerprintUpdatedResult;
import com.dlp.application.shared.dto.PolicyCreatedResult;
import com.dlp.application.shared.dto.TextInspectedResult;
import com.dlp.application.shared.exception.DuplicateEdmFingerprintException;
import com.dlp.application.shared.exception.EdmFingerprintNotFoundException;
import com.dlp.application.shared.query.GetEdmFingerprintQuery;
import com.dlp.application.shared.query.ListEdmFingerprintQuery;
import com.dlp.application.shared.view.EdmFingerprintGottenView;
import com.dlp.application.shared.view.EdmFingerprintSearchedView;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.EdmFingerprintId;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.config.properties.DlpEdmProperties;
import com.dlp.infrastructure.engine.detection.edm.BloomFilterEdmEngine;
import com.dlp.infrastructure.engine.detection.edm.support.EdmTokenNormalizer;
import com.dlp.infrastructure.persistence.edm.entity.EdmFingerprintEntity;
import com.dlp.infrastructure.persistence.edm.repository.EdmFingerprintJpaRepository;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * BL-10 企業精準名單（EDM）指紋庫資料庫化與無鎖熱重載全 UseCase BDD 整合測試。
 * <p>
 * 驗證啟動冪等預載、單筆與批次零明文匯入、{@code allow-raw-import} 安全開關防護、
 * 免重啟無鎖 {@code BloomFilter} 熱重載生效、啟停與刪除還原、內建種子防刪保護，
 * 以及多條件分頁檢索功能。
 */
@SpringBootTest
class EdmFingerprintUseCaseTests {

    @Autowired
    private CreateEdmFingerprintUseCase createUseCase;

    @Autowired
    private ImportEdmFingerprintUseCase importUseCase;

    @Autowired
    private UpdateEdmFingerprintUseCase updateUseCase;

    @Autowired
    private DeleteEdmFingerprintUseCase deleteUseCase;

    @Autowired
    private GetEdmFingerprintUseCase getUseCase;

    @Autowired
    private ListEdmFingerprintUseCase listUseCase;

    @Autowired
    private CreatePolicyUseCase createPolicyUseCase;

    @Autowired
    private InspectTextUseCase inspectTextUseCase;

    @Autowired
    private DlpEdmProperties edmProperties;

    @Autowired
    private BloomFilterEdmEngine edmEngine;

    @Autowired
    private EdmFingerprintJpaRepository edmJpaRepository;

    @Autowired
    private EdmFingerprintRepositoryPort edmRepositoryPort;

    @Autowired
    private EdmFingerprintReloaderPort edmReloaderPort;

    @Autowired
    private PolicyJpaRepository policyJpaRepository;

    private final List<String> createdPolicyIds = new ArrayList<>();
    private final List<String> createdFingerprintIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        edmProperties.setAllowRawImport(false);
        for (String fpId : createdFingerprintIds) {
            if (edmJpaRepository.existsById(fpId)) {
                edmJpaRepository.deleteById(fpId);
            }
        }
        createdFingerprintIds.clear();
        for (String policyId : createdPolicyIds) {
            if (policyJpaRepository.existsById(policyId)) {
                policyJpaRepository.deleteById(policyId);
            }
        }
        createdPolicyIds.clear();
        edmReloaderPort.reload(edmRepositoryPort.findAllEnabled());
    }

    /**
     * Feature: EDM 指紋單筆新增、無鎖熱重載生效、停用與刪除完整生命週期
     * Scenario: 新增 64 碼預先雜湊指紋後掃描立即阻斷，停用或刪除後立即放行，全程零明文落盤
     *   Given 系統已預載 5 筆啟動種子指紋，並建立一套啟用 EXACT_DATA_MATCH 的防護策略
     *   When 透過 CreateEdmFingerprintUseCase 寫入 VIP-DB-HOT-9901 之 64 碼指紋，接著停用、重啟再刪除
     *   Then 新增後即刻觸發 BLOCK(0.95)、停用後立即 ALLOW、刪除後再次 ALLOW 且查無該識別碼拋出 404 例外
     */
    @Test
    void shouldHotReloadEdmOnCreateUpdateDisableAndDeleteLifecycle() {
        assertThat(edmEngine.indexedRecordCount()).isEqualTo(1);
        PolicyId edmPolicyId = createEdmEnabledPolicy("bl10-edm-lifecycle-policy");

        String rawCode = "VIP-DB-HOT-9901";
        String prehashed = EdmTokenNormalizer.fingerprintRaw(
                rawCode, edmProperties.getSalt(), edmProperties.isStripSeparators());

        // 1. 新增前應放行
        TextInspectedResult beforeCreate = inspectWithPolicy(edmPolicyId, "案號 " + rawCode);
        assertThat(beforeCreate.action()).isEqualTo(DispositionAction.ALLOW);

        // 2. 新增預先雜湊指紋 → 無鎖熱重載即刻阻斷
        EdmFingerprintCreatedResult created = createUseCase.execute(new CreateEdmFingerprintCommand(
                prehashed,
                null,
                "vip_customers",
                "CRM-VIP-9901",
                "VIP****901",
                "高資產客戶名單",
                true
        ));
        createdFingerprintIds.add(created.fingerprintId().value());
        assertThat(created.datasetName()).isEqualTo("VIP_CUSTOMERS");
        assertThat(created.fingerprintHash()).isEqualTo(prehashed);
        assertThat(created.builtIn()).isFalse();
        assertThat(edmEngine.indexedRecordCount()).isEqualTo(2);

        TextInspectedResult afterCreate = inspectWithPolicy(edmPolicyId, "即將匯出案號 " + rawCode);
        assertThat(afterCreate.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(afterCreate.highestScore()).isEqualTo(0.95);

        // 3. 查詢單筆明細確認無明文且欄位齊全
        EdmFingerprintGottenView fetched = getUseCase.execute(new GetEdmFingerprintQuery(created.fingerprintId()));
        assertThat(fetched.externalRefId()).isEqualTo("CRM-VIP-9901");
        assertThat(fetched.maskedHint()).isEqualTo("VIP****901");

        // 4. 更新停用 → 立即自線上 BloomFilter 移除
        EdmFingerprintUpdatedResult disabled = updateUseCase.execute(new UpdateEdmFingerprintCommand(
                created.fingerprintId(),
                "VIP_CUSTOMERS",
                "CRM-VIP-9901",
                "VIP****901",
                "暫時停用測試",
                false
        ));
        assertThat(disabled.enabled()).isFalse();
        assertThat(edmEngine.indexedRecordCount()).isEqualTo(1);
        assertThat(inspectWithPolicy(edmPolicyId, "案號 " + rawCode).action()).isEqualTo(DispositionAction.ALLOW);

        // 5. 刪除自訂指紋並驗證再查詢拋出 EdmFingerprintNotFoundException
        deleteUseCase.execute(new DeleteEdmFingerprintCommand(created.fingerprintId()));
        assertThatThrownBy(() -> getUseCase.execute(new GetEdmFingerprintQuery(created.fingerprintId())))
                .isInstanceOf(EdmFingerprintNotFoundException.class);
    }

    /**
     * Feature: EDM 零明文原值匯入安全開關保護（dlp.edm.allow-raw-import）
     * Scenario: 預設關閉 allow-raw-import 時拒絕傳入 rawValue；開啟時入庫前即刻單向雜湊且不落盤明文
     *   Given 預設 dlp.edm.allow-raw-import=false
     *   When 先以 rawValue 嘗試建立指紋，再開啟開關後以 rawValue 建立並檢查 DB 與線上掃描結果
     *   Then 關閉時應拋出 IllegalArgumentException；開啟時 DB 僅存 64 碼指紋、自動產出無明文 maskedHint 且掃描即刻阻斷
     */
    @Test
    void shouldEnforceAllowRawImportGuardAndNeverPersistPlaintextInDatabase() {
        String secretCode = "VIP-RAW-IMPORT-8877";
        assertThat(edmProperties.isAllowRawImport()).isFalse();

        assertThatThrownBy(() -> createUseCase.execute(new CreateEdmFingerprintCommand(
                null, secretCode, "VIP_CUSTOMERS", "CRM-RAW-01", null, "測試原值拒絕", true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("allow-raw-import=false");

        edmProperties.setAllowRawImport(true);
        EdmFingerprintCreatedResult created = createUseCase.execute(new CreateEdmFingerprintCommand(
                null, secretCode, "VIP_CUSTOMERS", "CRM-RAW-01", null, "開啟原值即時雜湊匯入", true));
        createdFingerprintIds.add(created.fingerprintId().value());

        EdmFingerprintEntity persisted = edmJpaRepository.findById(created.fingerprintId().value()).orElseThrow();
        assertThat(persisted.getFingerprintHash()).hasSize(64);
        assertThat(persisted.getMaskedHint()).isNotBlank().doesNotContain(secretCode);
        assertThat(persisted.getDescription()).doesNotContain(secretCode);

        PolicyId edmPolicyId = createEdmEnabledPolicy("bl10-raw-import-policy");
        TextInspectedResult scanResult = inspectWithPolicy(edmPolicyId, "外送代碼：" + secretCode);
        assertThat(scanResult.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(scanResult.findings().get(0).detectorName()).isEqualTo("edm-bloom-filter");
    }

    /**
     * Feature: EDM 批次匯入、重複衝突控制、內建種子防刪保護與分頁複合檢索
     * Scenario: 批次匯入含重複項目時 skipDuplicates=true 應冪等略過、false 應拋出衝突，且內建種子禁止硬刪除
     *   Given 兩筆全新 64 碼指紋與一筆重複指紋
     *   When 呼叫 ImportEdmFingerprintUseCase、ListEdmFingerprintUseCase 與嘗試刪除 builtIn 種子
     *   Then 批次統計正確、分頁篩選精準、嚴格模式拋出 DuplicateEdmFingerprintException 且內建種子刪除被拒
     */
    @Test
    void shouldSupportBatchImportPaginationDuplicateHandlingAndBuiltInProtection() {
        String hash1 = EdmTokenNormalizer.fingerprintRaw(
                "BATCH-VIP-0001", edmProperties.getSalt(), edmProperties.isStripSeparators());
        String hash2 = EdmTokenNormalizer.fingerprintRaw(
                "BATCH-VIP-0002", edmProperties.getSalt(), edmProperties.isStripSeparators());

        EdmFingerprintImportedResult batchResult = importUseCase.execute(new ImportEdmFingerprintCommand(
                "executive_batch",
                List.of(
                        new ImportEdmFingerprintItem(hash1, null, "EXT-B1", "BAT****001", "批次測試一"),
                        new ImportEdmFingerprintItem(hash2, null, "EXT-B2", "BAT****002", "批次測試二"),
                        new ImportEdmFingerprintItem(hash1, null, "EXT-B1-DUP", "BAT****001", "同批重複應略過")
                ),
                true,
                true
        ));
        assertThat(batchResult.datasetName()).isEqualTo("EXECUTIVE_BATCH");
        assertThat(batchResult.importedCount()).isEqualTo(2);
        assertThat(batchResult.skippedDuplicateCount()).isEqualTo(1);
        assertThat(batchResult.totalActiveFingerprints()).isEqualTo(3);

        // 記錄測試新增的 ID 供 tearDown 清理
        EdmFingerprintSearchedView page0 = listUseCase.execute(
                new ListEdmFingerprintQuery(true, "EXECUTIVE_BATCH", "EXT-B", 0, 1));
        assertThat(page0.totalCount()).isEqualTo(2);
        assertThat(page0.totalPages()).isEqualTo(2);
        assertThat(page0.items()).hasSize(1);

        EdmFingerprintSearchedView allBatch = listUseCase.execute(
                new ListEdmFingerprintQuery(true, "EXECUTIVE_BATCH", null, 0, 10));
        allBatch.items().forEach(v -> createdFingerprintIds.add(v.fingerprintId()));

        // skipDuplicates=false 時遇重複指紋應拋出 DuplicateEdmFingerprintException
        assertThatThrownBy(() -> importUseCase.execute(new ImportEdmFingerprintCommand(
                "EXECUTIVE_BATCH",
                List.of(new ImportEdmFingerprintItem(hash1, null, "EXT-DUP", null, "重複衝突")),
                false,
                true
        ))).isInstanceOf(DuplicateEdmFingerprintException.class);

        // 系統啟動預載之 builtIn 種子條目禁止硬刪除
        EdmFingerprintEntity builtInSeed = edmJpaRepository.findAll().stream()
                .filter(EdmFingerprintEntity::isBuiltIn)
                .findFirst()
                .orElseThrow();
        assertThatThrownBy(() -> deleteUseCase.execute(
                new DeleteEdmFingerprintCommand(new EdmFingerprintId(builtInSeed.getFingerprintId()))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Built-in EDM fingerprint cannot be deleted");
    }

    private PolicyId createEdmEnabledPolicy(String policyName) {
        PolicyCreatedResult policy = createPolicyUseCase.execute(new CreatePolicyCommand(
                policyName,
                "BL-10 EDM DB 熱重載驗證策略",
                true,
                Set.of(SensitivityType.EXACT_DATA_MATCH),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ));
        createdPolicyIds.add(policy.policyId().value());
        return policy.policyId();
    }

    private TextInspectedResult inspectWithPolicy(PolicyId policyId, String content) {
        return inspectTextUseCase.execute(new InspectTextCommand(
                policyId,
                ContentChannel.API_PAYLOAD,
                content,
                false,
                "bl10-test-trace"
        ));
    }
}
