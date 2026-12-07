package com.dlp.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.port.in.CreatePatternRuleUseCase;
import com.dlp.application.port.in.GetPatternRuleUseCase;
import com.dlp.application.port.in.InspectTextUseCase;
import com.dlp.application.port.in.ListPatternRuleUseCase;
import com.dlp.application.port.in.ListPatternValidatorUseCase;
import com.dlp.application.port.in.UpdatePatternRuleUseCase;
import com.dlp.application.port.out.PatternRuleReloaderPort;
import com.dlp.application.port.out.PatternRuleRepositoryPort;
import com.dlp.application.shared.command.CreatePatternRuleCommand;
import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.command.UpdatePatternRuleCommand;
import com.dlp.application.shared.dto.PatternRuleCreatedResult;
import com.dlp.application.shared.dto.PatternRuleUpdatedResult;
import com.dlp.application.shared.dto.TextInspectedResult;
import com.dlp.application.shared.exception.DuplicatePatternRuleCodeException;
import com.dlp.application.shared.exception.PatternRuleNotFoundException;
import com.dlp.application.shared.query.GetPatternRuleQuery;
import com.dlp.application.shared.query.ListPatternRuleQuery;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.RuleId;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.view.PatternRuleGottenView;
import com.dlp.application.shared.view.PatternRuleSearchedView;
import com.dlp.application.shared.view.PatternValidatorSearchedView;
import com.dlp.config.init.DlpSampleDataInitializer;
import com.dlp.infrastructure.engine.detection.pattern.Re2jPatternDetectionEngine;
import com.dlp.infrastructure.engine.detection.pattern.validator.BuiltInPatternValidatorStrategies;
import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorRegistry;
import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorStrategy;
import com.dlp.infrastructure.persistence.patternrule.repository.PatternRuleJpaRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * L1 可自訂正則規則庫、Function Configurable 參數化驗證器與無鎖熱重載端對端整合測試（P3-11）。
 * <p>
 * 驗證啟動期預載 12 條內建規則、開放式驗證器動態探索、純 JSON 設定跨國數學檢核規則
 * （日本 My Number {@code WEIGHTED_MODULO}、歐盟 {@code MOD97_IBAN}、企業 {@code CIDR_MATCH}）、
 * 多雲金鑰 {@code SHANNON_ENTROPY} 即時熱重載，以及 OCP 外掛策略擴充性。
 */
@SpringBootTest
class PatternRuleUseCaseTests {

    @Autowired
    private CreatePatternRuleUseCase createPatternRuleUseCase;

    @Autowired
    private UpdatePatternRuleUseCase updatePatternRuleUseCase;

    @Autowired
    private GetPatternRuleUseCase getPatternRuleUseCase;

    @Autowired
    private ListPatternRuleUseCase listPatternRuleUseCase;

    @Autowired
    private ListPatternValidatorUseCase listPatternValidatorUseCase;

    @Autowired
    private InspectTextUseCase inspectTextUseCase;

    @Autowired
    private Re2jPatternDetectionEngine patternDetectionEngine;

    @Autowired
    private PatternRuleJpaRepository patternRuleJpaRepository;

    @Autowired
    private PatternRuleRepositoryPort patternRuleRepositoryPort;

    @Autowired
    private PatternRuleReloaderPort patternRuleReloaderPort;

    @AfterEach
    void tearDown() {
        // 清理測試期間動態新增之規則（保留 12 條內建規則與 4 筆示範待命範本）並刷新線上快照
        patternRuleJpaRepository.findAll().stream()
                .filter(entity -> !entity.isBuiltIn()
                        && !DlpSampleDataInitializer.SAMPLE_PATTERN_RULE_IDS.contains(entity.getRuleId()))
                .forEach(entity -> patternRuleJpaRepository.deleteById(entity.getRuleId()));
        patternRuleReloaderPort.reload(patternRuleRepositoryPort.findAllEnabled());
    }

    /**
     * Feature: 啟動期冪等預載 12 條內建規則與開放式驗證器動態探索
     * Scenario: 應用啟動後應預載 12 條 builtIn 規則，並透過 ListPatternValidatorUseCase 動態曝光 10 組內建驗證器
     *   Given 系統已完成啟動初始化 DlpDefaultPatternRuleInitializer 與 PatternValidatorRegistry
     *   When 呼叫 ListPatternRuleUseCase、GetPatternRuleUseCase 與 ListPatternValidatorUseCase
     *   Then 預設規則總數為 12、TW 區域規則為 5、且可用驗證器包含 WEIGHTED_MODULO、MOD97_IBAN、CIDR_MATCH 與 SHANNON_ENTROPY
     */
    @Test
    void shouldSeedTwelveBuiltInPatternRulesAndListRegisteredValidators() {
        PatternRuleSearchedView enabledAll = listPatternRuleUseCase.execute(
                new ListPatternRuleQuery(true, null, null, null));
        assertThat(enabledAll.totalCount()).isEqualTo(12);
        assertThat(enabledAll.items()).allSatisfy(item -> assertThat(item.builtIn()).isTrue());
        assertThat(patternDetectionEngine.activeRuleCount()).isEqualTo(12);

        // 全量檢索（含未啟用）應包含 12 條內建啟用規則 + 4 筆示範待命自訂規則 = 16 筆
        PatternRuleSearchedView allIncludingStandby = listPatternRuleUseCase.execute(
                new ListPatternRuleQuery(false, null, null, null));
        assertThat(allIncludingStandby.totalCount()).isEqualTo(16);

        PatternRuleSearchedView twOnly = listPatternRuleUseCase.execute(
                new ListPatternRuleQuery(true, "TW", null, null));
        assertThat(twOnly.totalCount()).isEqualTo(5);

        PatternRuleGottenView twIdRule = getPatternRuleUseCase.execute(
                new GetPatternRuleQuery(new RuleId("pattern-tw-national-id")));
        assertThat(twIdRule.ruleCode()).isEqualTo("TW_NATIONAL_ID");
        assertThat(twIdRule.validatorType()).isEqualTo("TW_NATIONAL_ID");
        assertThat(twIdRule.builtIn()).isTrue();

        PatternValidatorSearchedView validators = listPatternValidatorUseCase.execute();
        assertThat(validators.totalCount()).isEqualTo(10);
        assertThat(validators.items())
                .extracting(v -> v.code())
                .contains("NONE", "SHANNON_ENTROPY", "WEIGHTED_MODULO", "MOD97_IBAN", "CIDR_MATCH", "LUHN");
    }

    /**
     * Feature: 動態新增多雲 API Key 正則規則與零停機熱重載
     * Scenario: 新增 Stripe Live Key 規則並以 validatorConfig 傳入 minEntropy=3.3 後應立即攔截高熵金鑰並排除假範例，停用後立即失效
     *   Given 系統尚未內建 Stripe sk_live_ 金鑰規則
     *   When 新增 CLOUD_STRIPE_LIVE_KEY（validatorType=SHANNON_ENTROPY, validatorConfig={minEntropy: 3.3}）並掃描
     *   Then 高熵真金鑰立即被 BLOCK(1.0)、低熵重複假金鑰 ALLOW；停用該規則後再次掃描回復 ALLOW
     */
    @Test
    void shouldHotReloadCustomCloudRuleOnCreateAndRemoveOnDisable() {
        // 執行期動態組裝合成測試金鑰，避免靜態掃描工具誤判為真實外洩憑證
        String stripePrefix = "sk_" + "live_";
        String realStripeKey = stripePrefix + "9xK2mP7qR4vT8wZ1bN6cY3fH5jL0dG";
        String fakeLowEntropyKey = stripePrefix + "a".repeat(30);

        TextInspectedResult beforeCreate = inspectTextUseCase.execute(new InspectTextCommand(
                null,
                ContentChannel.TEXT,
                "Stripe 金鑰：" + realStripeKey,
                false,
                "p3-before-create"
        ));
        assertThat(beforeCreate.action()).isEqualTo(DispositionAction.ALLOW);

        PatternRuleCreatedResult created = createPatternRuleUseCase.execute(new CreatePatternRuleCommand(
                "CLOUD_STRIPE_LIVE_KEY",
                "GLOBAL",
                "CLOUD_SECRET",
                SensitivityType.API_KEY,
                "\\bsk_live_[0-9A-Za-z]{24,}\\b",
                "SHANNON_ENTROPY",
                Map.of("minEntropy", 3.3),
                0.55,
                0.35,
                0.10,
                List.of("stripe", "金鑰", "secret"),
                true
        ));
        assertThat(created.builtIn()).isFalse();
        assertThat(created.validatorConfig()).containsEntry("minEntropy", 3.3);
        assertThat(patternDetectionEngine.activeRuleCount()).isEqualTo(13);

        TextInspectedResult afterCreate = inspectTextUseCase.execute(new InspectTextCommand(
                null,
                ContentChannel.API_PAYLOAD,
                "Stripe 金鑰：" + realStripeKey,
                false,
                "p3-after-create-real"
        ));
        assertThat(afterCreate.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(afterCreate.highestScore()).isEqualTo(1.0);
        assertThat(afterCreate.processedContent()).isNull();

        TextInspectedResult dummyScan = inspectTextUseCase.execute(new InspectTextCommand(
                null,
                ContentChannel.TEXT,
                "Stripe 範例：" + fakeLowEntropyKey,
                false,
                "p3-after-create-dummy"
        ));
        assertThat(dummyScan.action()).isEqualTo(DispositionAction.ALLOW);

        PatternRuleUpdatedResult disabled = updatePatternRuleUseCase.execute(new UpdatePatternRuleCommand(
                created.ruleId(),
                "GLOBAL",
                "CLOUD_SECRET",
                SensitivityType.API_KEY,
                "\\bsk_live_[0-9A-Za-z]{24,}\\b",
                "SHANNON_ENTROPY",
                Map.of("minEntropy", 3.3),
                0.55,
                0.35,
                0.10,
                List.of("stripe", "金鑰", "secret"),
                false
        ));
        assertThat(disabled.enabled()).isFalse();
        assertThat(patternDetectionEngine.activeRuleCount()).isEqualTo(12);

        TextInspectedResult afterDisable = inspectTextUseCase.execute(new InspectTextCommand(
                null,
                ContentChannel.TEXT,
                "Stripe 金鑰：" + realStripeKey,
                false,
                "p3-after-disable"
        ));
        assertThat(afterDisable.action()).isEqualTo(DispositionAction.ALLOW);
    }

    /**
     * Feature: 純 JSON 參數化通用驗證器（免寫 Java 程式碼擴充跨國法規與企業網段）
     * Scenario: 以 WEIGHTED_MODULO 配置日本 12 碼 My Number、以 MOD97_IBAN 配置德國銀行帳號、以 CIDR_MATCH 配置企業 CGNAT 網段，並驗證 OCP 外掛策略可無縫掛載
     *   Given 系統內建參數化驗證器引擎（WEIGHTED_MODULO、MOD97_IBAN、CIDR_MATCH）
     *   When 僅透過 CreatePatternRuleCommand 與 validatorConfig JSON 新增上述三條規則並掃描合法與非法樣本
     *   Then 合法日本 My Number、合法德國 IBAN 與 CGNAT 網段 IP 全數即時攔截，非法檢核碼與非目標國／非目標網段全數淘汰
     */
    @Test
    void shouldConfigureCrossBorderAndCorporateRulesPurelyViaJsonValidatorConfigAndSupportPluginOcp() {
        // 1. 日本 12 碼 My Number（純 JSON 配置 WEIGHTED_MODULO，免改碼）
        createPatternRuleUseCase.execute(new CreatePatternRuleCommand(
                "JP_MY_NUMBER",
                "JP",
                "PII",
                SensitivityType.TW_NATIONAL_ID,
                "\\b\\d{12}\\b",
                "WEIGHTED_MODULO",
                Map.of(
                        "weights", List.of(6, 5, 4, 3, 2, 7, 6, 5, 4, 3, 2),
                        "modulo", 11,
                        "checkDigitMode", "COMPLEMENT_OR_ZERO_IF_GE_10",
                        "stripNonDigits", true
                ),
                0.50,
                0.45,
                0.05,
                List.of("マイナンバー", "my number"),
                true
        ));

        // 123456789018：加權和=212，212%11=3，11-3=8（合法）
        TextInspectedResult validJp = inspectTextUseCase.execute(new InspectTextCommand(
                null, ContentChannel.TEXT, "My Number 123456789018", false, "jp-valid"));
        assertThat(validJp.action()).isEqualTo(DispositionAction.BLOCK);

        // 123456789019：檢核碼錯誤（應淘汰 ALLOW）
        TextInspectedResult invalidJp = inspectTextUseCase.execute(new InspectTextCommand(
                null, ContentChannel.TEXT, "My Number 123456789019", false, "jp-invalid"));
        assertThat(invalidJp.action()).isEqualTo(DispositionAction.ALLOW);

        // 2. 歐盟德國 IBAN（純 JSON 配置 MOD97_IBAN + allowedCountries=["DE"]）
        createPatternRuleUseCase.execute(new CreatePatternRuleCommand(
                "EU_DE_IBAN",
                "EU",
                "FINANCE",
                SensitivityType.CREDIT_CARD,
                "\\b[A-Z]{2}\\d{2}[A-Z0-9]{11,30}\\b",
                "MOD97_IBAN",
                Map.of("allowedCountries", List.of("DE"), "minLength", 22, "maxLength", 22),
                0.50,
                0.45,
                0.05,
                List.of("iban", "帳戶"),
                true
        ));

        TextInspectedResult validDeIban = inspectTextUseCase.execute(new InspectTextCommand(
                null, ContentChannel.TEXT, "IBAN DE89370400440532013000", false, "iban-valid"));
        assertThat(validDeIban.action()).isEqualTo(DispositionAction.BLOCK);

        TextInspectedResult badChecksumIban = inspectTextUseCase.execute(new InspectTextCommand(
                null, ContentChannel.TEXT, "IBAN DE89370400440532013001", false, "iban-bad"));
        assertThat(badChecksumIban.action()).isEqualTo(DispositionAction.ALLOW);

        // 3. 企業 CGNAT 專線網段（純 JSON 配置 CIDR_MATCH）
        createPatternRuleUseCase.execute(new CreatePatternRuleCommand(
                "CORP_CGNAT_IP",
                "GLOBAL",
                "INFRA",
                SensitivityType.INTERNAL_IP,
                "\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b",
                "CIDR_MATCH",
                Map.of("cidrs", List.of("100.64.0.0/10")),
                0.60,
                0.35,
                0.05,
                List.of("vpc", "專線"),
                true
        ));

        TextInspectedResult hitCidr = inspectTextUseCase.execute(new InspectTextCommand(
                null, ContentChannel.TEXT, "VPC 節點 100.64.12.34", false, "cidr-hit"));
        assertThat(hitCidr.action()).isEqualTo(DispositionAction.BLOCK);

        TextInspectedResult missCidr = inspectTextUseCase.execute(new InspectTextCommand(
                null, ContentChannel.TEXT, "外部節點 100.128.0.1", false, "cidr-miss"));
        assertThat(missCidr.action()).isEqualTo(DispositionAction.ALLOW);

        // 4. OCP 外掛擴充性驗證：外部自訂策略不改核心即可直接註冊進 PatternValidatorRegistry
        PatternValidatorStrategy pluginStrategy = new PatternValidatorStrategy() {
            @Override
            public String code() {
                return "CUSTOM_PREFIX_CHECK";
            }

            @Override
            public String description() {
                return "外掛示範驗證器";
            }

            @Override
            public Predicate<String> create(Map<String, Object> config) {
                String requiredPrefix = String.valueOf(config.getOrDefault("prefix", "CORP-"));
                return value -> value != null && value.startsWith(requiredPrefix);
            }
        };
        List<PatternValidatorStrategy> merged = new ArrayList<>(BuiltInPatternValidatorStrategies.all());
        merged.add(pluginStrategy);
        PatternValidatorRegistry customRegistry = new PatternValidatorRegistry(merged);
        Predicate<String> pluginPredicate = customRegistry.resolve("CUSTOM_PREFIX_CHECK", Map.of("prefix", "VIP-"));
        assertThat(pluginPredicate.test("VIP-999")).isTrue();
        assertThat(pluginPredicate.test("GEN-999")).isFalse();
    }

    /**
     * Feature: 正則規則寫入期安全檢核與異常防護
     * Scenario: 傳入非法正則、回溯正則、未註冊驗證器代碼、不合法 validatorConfig、重複代碼或查無 ID 時，應各自拋出例外且不污染線上快照
     *   Given 系統已載入 12 條內建規則
     *   When 分別嘗試寫入非法語法、後向參照、未知驗證器、缺參數、重複 ruleCode 與查詢不存在 ID
     *   Then 均被精準攔截並拋出對應業務例外，且線上快照維持 12 條
     */
    @Test
    void shouldRejectInvalidRegexUnknownValidatorInvalidConfigDuplicateCodeAndUnknownRuleId() {
        // 1. 非法未閉合括號正則
        assertThatThrownBy(() -> createPatternRuleUseCase.execute(new CreatePatternRuleCommand(
                "BAD_REGEX_RULE", "GLOBAL", "CLOUD_SECRET", SensitivityType.API_KEY,
                "([unclosed", "NONE", Map.of(), 0.5, 0.2, 0.1, List.of(), true
        ))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("RE2/J");

        // 2. RE2/J 刻意不支援之回溯後向參照語法（防 ReDoS）
        assertThatThrownBy(() -> createPatternRuleUseCase.execute(new CreatePatternRuleCommand(
                "BACKREF_REGEX_RULE", "GLOBAL", "CLOUD_SECRET", SensitivityType.API_KEY,
                "([a-z]+)\\1", "NONE", Map.of(), 0.5, 0.2, 0.1, List.of(), true
        ))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("RE2/J");

        // 3. 未註冊之驗證器代碼
        assertThatThrownBy(() -> createPatternRuleUseCase.execute(new CreatePatternRuleCommand(
                "UNKNOWN_VALIDATOR_RULE", "GLOBAL", "CLOUD_SECRET", SensitivityType.API_KEY,
                "tok_[a-zA-Z0-9]{16}", "NON_EXISTENT_VALIDATOR", Map.of(), 0.5, 0.3, 0.1, List.of(), true
        ))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unknown pattern validatorType");

        // 4. SHANNON_ENTROPY 缺少 minEntropy 參數
        assertThatThrownBy(() -> createPatternRuleUseCase.execute(new CreatePatternRuleCommand(
                "MISSING_ENTROPY_RULE", "GLOBAL", "CLOUD_SECRET", SensitivityType.API_KEY,
                "tok_[a-zA-Z0-9]{16}", "SHANNON_ENTROPY", Map.of(), 0.5, 0.3, 0.1, List.of(), true
        ))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("minEntropy");

        // 5. 重複使用既有內建規則代碼 TW_NATIONAL_ID
        assertThatThrownBy(() -> createPatternRuleUseCase.execute(new CreatePatternRuleCommand(
                "TW_NATIONAL_ID", "TW", "PII", SensitivityType.TW_NATIONAL_ID,
                "[A-Z][12]\\d{8}", "TW_NATIONAL_ID", Map.of(), 0.4, 0.4, 0.2, List.of(), true
        ))).isInstanceOf(DuplicatePatternRuleCodeException.class);

        // 6. 查詢不存在之規則 ID
        assertThatThrownBy(() -> getPatternRuleUseCase.execute(
                new GetPatternRuleQuery(new RuleId("pattern-non-existent"))))
                .isInstanceOf(PatternRuleNotFoundException.class);

        assertThat(patternDetectionEngine.activeRuleCount()).isEqualTo(12);
    }
}
