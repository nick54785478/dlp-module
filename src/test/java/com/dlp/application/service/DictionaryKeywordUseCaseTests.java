package com.dlp.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.port.in.CreateDictionaryKeywordUseCase;
import com.dlp.application.port.in.CreatePolicyUseCase;
import com.dlp.application.port.in.DeleteDictionaryKeywordUseCase;
import com.dlp.application.port.in.GetDictionaryKeywordUseCase;
import com.dlp.application.port.in.InspectTextUseCase;
import com.dlp.application.port.in.ListDictionaryKeywordUseCase;
import com.dlp.application.port.in.UpdateDictionaryKeywordUseCase;
import com.dlp.application.port.out.DictionaryKeywordReloaderPort;
import com.dlp.application.port.out.DictionaryKeywordRepositoryPort;
import com.dlp.application.shared.command.CreateDictionaryKeywordCommand;
import com.dlp.application.shared.command.CreatePolicyCommand;
import com.dlp.application.shared.command.DeleteDictionaryKeywordCommand;
import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.command.UpdateDictionaryKeywordCommand;
import com.dlp.application.shared.dto.DictionaryKeywordCreatedResult;
import com.dlp.application.shared.dto.DictionaryKeywordUpdatedResult;
import com.dlp.application.shared.dto.PolicyCreatedResult;
import com.dlp.application.shared.dto.TextInspectedResult;
import com.dlp.application.shared.exception.DictionaryKeywordNotFoundException;
import com.dlp.application.shared.exception.DuplicateDictionaryKeywordException;
import com.dlp.application.shared.query.GetDictionaryKeywordQuery;
import com.dlp.application.shared.query.ListDictionaryKeywordQuery;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DictionaryKeywordId;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.view.DictionaryKeywordGottenView;
import com.dlp.application.shared.view.DictionaryKeywordSearchedView;
import com.dlp.config.config.DlpDefaultPolicyConfig;
import com.dlp.config.init.DlpSampleDataInitializer;
import com.dlp.infrastructure.engine.detection.dictionary.AhoCorasickDictionaryEngine;
import com.dlp.infrastructure.persistence.audit.repository.InspectionAuditJpaRepository;
import com.dlp.infrastructure.persistence.dictionary.repository.DictionaryKeywordJpaRepository;
import com.dlp.infrastructure.persistence.finding.repository.InspectionFindingJpaRepository;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * L1 敏感詞典資料庫化與無鎖熱重載 UseCase 整合測試（P3-12）。
 * <p>
 * 驗證啟動期 10 個內建預設詞冪等預載、自訂詞彙免重啟熱重載即刻阻斷、
 * 不分大小寫唯一性防重複、更新停用／刪除即刻下線，以及內建詞禁止硬刪除保護。
 */
@SpringBootTest
class DictionaryKeywordUseCaseTests {

    private static final Set<String> SEEDED_POLICY_IDS = Set.of(
            DlpDefaultPolicyConfig.DEFAULT_POLICY_ID,
            DlpSampleDataInitializer.AI_STRICT_POLICY_ID,
            DlpSampleDataInitializer.INTERNAL_AUDIT_POLICY_ID
    );

    @Autowired
    private CreatePolicyUseCase createPolicyUseCase;

    @Autowired
    private CreateDictionaryKeywordUseCase createUseCase;

    @Autowired
    private UpdateDictionaryKeywordUseCase updateUseCase;

    @Autowired
    private GetDictionaryKeywordUseCase getUseCase;

    @Autowired
    private ListDictionaryKeywordUseCase listUseCase;

    @Autowired
    private DeleteDictionaryKeywordUseCase deleteUseCase;

    @Autowired
    private InspectTextUseCase inspectTextUseCase;

    @Autowired
    private AhoCorasickDictionaryEngine dictionaryEngine;

    @Autowired
    private DictionaryKeywordJpaRepository dictionaryKeywordJpaRepository;

    @Autowired
    private DictionaryKeywordRepositoryPort dictionaryKeywordRepositoryPort;

    @Autowired
    private DictionaryKeywordReloaderPort dictionaryKeywordReloaderPort;

    @Autowired
    private InspectionAuditJpaRepository inspectionAuditJpaRepository;

    @Autowired
    private InspectionFindingJpaRepository inspectionFindingJpaRepository;

    @Autowired
    private PolicyJpaRepository policyJpaRepository;

    @AfterEach
    void tearDown() {
        inspectionFindingJpaRepository.deleteAll();
        inspectionAuditJpaRepository.deleteAll();
        policyJpaRepository.findAll().stream()
                .filter(p -> !SEEDED_POLICY_IDS.contains(p.getPolicyId()))
                .forEach(p -> policyJpaRepository.deleteById(p.getPolicyId()));
        dictionaryKeywordJpaRepository.findAll().stream()
                .filter(k -> !k.isBuiltIn())
                .forEach(k -> dictionaryKeywordJpaRepository.deleteById(k.getKeywordId()));
        dictionaryKeywordReloaderPort.reload(dictionaryKeywordRepositoryPort.findAllEnabled());
    }

    /**
     * Feature: 預設敏感詞典啟動冪等預載與記憶體同步
     * Scenario: 系統啟動後應自動預載 10 個內建敏感詞彙（builtIn = true）並載入 Aho-Corasick 自動機
     *   Given 應用完成啟動並執行 DlpDefaultDictionaryInitializer
     *   When 查詢所有啟用中之敏感詞彙並檢查底層 AhoCorasickDictionaryEngine
     *   Then 資料庫與線上自動機皆具備 10 個啟用中之內建詞彙
     */
    @Test
    void shouldSeedTenBuiltInDictionaryKeywordsOnStartup() {
        DictionaryKeywordSearchedView all = listUseCase.execute(
                new ListDictionaryKeywordQuery(true, "CLASSIFICATION", null));

        assertThat(all.totalCount()).isEqualTo(10);
        assertThat(all.items()).allMatch(DictionaryKeywordGottenView::builtIn);
        assertThat(dictionaryEngine.keywordCount()).isEqualTo(10);
    }

    /**
     * Feature: 動態新增自訂敏感詞彙免重啟熱重載並立即攔截
     * Scenario: 新增併購專案代號 "Project-Orion" 後立即阻斷對應文本，且停用與刪除後即刻回復放行
     *   Given 含 "Project-Orion" 之純文字在新增前可正常放行（ALLOW）
     *   When 呼叫 CreateDictionaryKeywordUseCase 新增 "Project-Orion" (0.96)，隨後更新停用並刪除
     *   Then 新增後即刻觸發 BLOCK (0.96)；重複大小寫拋出 409 例外；停用與刪除後立即自線上快照移除回復 ALLOW
     */
    @Test
    void shouldHotReloadCustomDictionaryKeywordAcrossCreateDisableAndDelete() {
        PolicyCreatedResult dictPolicy = createPolicyUseCase.execute(new CreatePolicyCommand(
                "dict-hotreload-policy",
                "啟用敏感詞典熱重載測試策略",
                true,
                Set.of(SensitivityType.CUSTOM_KEYWORD),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ));
        String text = "會議紀錄：請準備 Project-Orion 第二階段盡職調查檔案。";

        // 1. 新增前應為 ALLOW
        TextInspectedResult beforeCreate = inspect(dictPolicy.policyId(), text);
        assertThat(beforeCreate.action()).isEqualTo(DispositionAction.ALLOW);

        // 2. 動態新增高風險併購專案代號（0.96 → BLOCK）
        DictionaryKeywordCreatedResult created = createUseCase.execute(new CreateDictionaryKeywordCommand(
                "Project-Orion",
                "PROJECT_CODE",
                0.96,
                "機密併購專案代號",
                true
        ));
        assertThat(created.builtIn()).isFalse();
        assertThat(dictionaryEngine.keywordCount()).isEqualTo(11);

        // 單筆查詢驗證
        DictionaryKeywordGottenView fetched = getUseCase.execute(new GetDictionaryKeywordQuery(created.keywordId()));
        assertThat(fetched.keyword()).isEqualTo("Project-Orion");
        assertThat(fetched.category()).isEqualTo("PROJECT_CODE");

        // 3. 不分大小寫防重複檢核
        assertThatThrownBy(() -> createUseCase.execute(new CreateDictionaryKeywordCommand(
                "project-orion", "PROJECT_CODE", 0.90, "重複測試", true)))
                .isInstanceOf(DuplicateDictionaryKeywordException.class);

        // 4. 不重啟立即於線上掃描觸發 BLOCK (0.96)
        TextInspectedResult afterCreate = inspect(dictPolicy.policyId(), text);
        assertThat(afterCreate.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(afterCreate.highestScore()).isEqualTo(0.96);
        assertThat(afterCreate.findings())
                .anyMatch(f -> f.sensitivityType() == SensitivityType.CUSTOM_KEYWORD);

        // 5. 更新為停用 → 立即自 Trie 快照移除，掃描回復 ALLOW
        DictionaryKeywordUpdatedResult disabled = updateUseCase.execute(new UpdateDictionaryKeywordCommand(
                created.keywordId(),
                "PROJECT_CODE",
                0.96,
                "專案已公開故停用",
                false
        ));
        assertThat(disabled.enabled()).isFalse();
        assertThat(dictionaryEngine.keywordCount()).isEqualTo(10);
        assertThat(inspect(dictPolicy.policyId(), text).action()).isEqualTo(DispositionAction.ALLOW);

        // 6. 刪除自訂詞彙 → 查無該詞彙
        deleteUseCase.execute(new DeleteDictionaryKeywordCommand(created.keywordId()));
        assertThatThrownBy(() -> getUseCase.execute(new GetDictionaryKeywordQuery(created.keywordId())))
                .isInstanceOf(DictionaryKeywordNotFoundException.class);
    }

    /**
     * Feature: 系統內建敏感詞彙刪除保護
     * Scenario: 嘗試硬刪除 builtIn = true 之內建詞彙（如「極機密」）應拋出 IllegalArgumentException
     *   Given 啟動預載之內建詞彙 dict-top-secret-zh（極機密）
     *   When 呼叫 DeleteDictionaryKeywordUseCase 嘗試硬刪除該內建詞彙
     *   Then 拋出 IllegalArgumentException 拒絕刪除，且該詞彙仍保留於資料庫與線上自動機
     */
    @Test
    void shouldRejectDeletingBuiltInDictionaryKeyword() {
        DictionaryKeywordId builtInId = new DictionaryKeywordId("dict-top-secret-zh");

        assertThatThrownBy(() -> deleteUseCase.execute(new DeleteDictionaryKeywordCommand(builtInId)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Built-in dictionary keyword cannot be deleted");

        DictionaryKeywordGottenView stillPresent = getUseCase.execute(new GetDictionaryKeywordQuery(builtInId));
        assertThat(stillPresent.keyword()).isEqualTo("極機密");
        assertThat(stillPresent.enabled()).isTrue();
    }

    private TextInspectedResult inspect(PolicyId policyId, String text) {
        return inspectTextUseCase.execute(new InspectTextCommand(
                policyId,
                ContentChannel.TEXT,
                text,
                false,
                "trace-dict-hotreload-test"
        ));
    }
}
