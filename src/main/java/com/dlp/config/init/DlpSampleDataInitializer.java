package com.dlp.config.init;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.CidrMatchValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.Mod97IbanValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.ShannonEntropyValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.WeightedModuloValidatorStrategy;
import com.dlp.infrastructure.persistence.patternrule.entity.PatternRuleEntity;
import com.dlp.infrastructure.persistence.patternrule.repository.PatternRuleJpaRepository;
import com.dlp.infrastructure.persistence.policy.entity.PolicyEntity;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import com.dlp.infrastructure.persistence.rule.entity.PolicyRuleEntity;
import com.dlp.infrastructure.persistence.rule.repository.PolicyRuleJpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * DLP 情境測試示範資料初始化器（Configuration Layer - Init）。
 * <p>
 * 於應用啟動時以冪等（Idempotent）方式寫入多組具差異化防護門檻的測試策略、策略規則明細，
 * 以及 4 筆示範用自訂正則規則範本（預設停用 {@code enabled = false}，供維運人員於 H2／Swagger
 * 直接檢視參數化驗證器 JSON 範例，並可一鍵改為啟用驗證熱重載）：
 * <ul>
 *   <li>{@code policy-default-tw}：標準台灣個資防護策略（0.4 / 0.7 / 0.9，部分遮罩）</li>
 *   <li>{@code policy-ai-strict}：AI 助手對話嚴格防護策略（0.3 / 0.5 / 0.75，全遮蔽／嚴格阻斷）</li>
 *   <li>{@code policy-internal-audit}：內網觀察期稽核策略（0.4 / 0.85 / 1.0，單向雜湊／低干擾稽核）</li>
 *   <li>4 筆示範自訂正則規則：{@code SAMPLE_STRIPE_LIVE_KEY}（{@code SHANNON_ENTROPY}）、
 *       {@code SAMPLE_JP_MY_NUMBER}（{@code WEIGHTED_MODULO}）、{@code SAMPLE_EU_IBAN}（{@code MOD97_IBAN}）、
 *       {@code SAMPLE_CORP_VPC_CIDR}（{@code CIDR_MATCH}）</li>
 * </ul>
 */
@Component
@Order(20)
public class DlpSampleDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DlpSampleDataInitializer.class);

    /** AI 助手對話嚴格防護策略識別碼 */
    public static final String AI_STRICT_POLICY_ID = "policy-ai-strict";

    /** 內網觀察期稽核策略識別碼 */
    public static final String INTERNAL_AUDIT_POLICY_ID = "policy-internal-audit";

    /** 示範自訂規則：Stripe Live Key（SHANNON_ENTROPY，預設待命停用） */
    public static final String SAMPLE_STRIPE_RULE_ID = "pattern-sample-stripe-key";

    /** 示範自訂規則：日本 12 碼 My Number（WEIGHTED_MODULO，預設待命停用） */
    public static final String SAMPLE_JP_MY_NUMBER_RULE_ID = "pattern-sample-jp-my-number";

    /** 示範自訂規則：歐盟銀行帳號 IBAN（MOD97_IBAN，預設待命停用） */
    public static final String SAMPLE_EU_IBAN_RULE_ID = "pattern-sample-eu-iban";

    /** 示範自訂規則：企業 CGNAT／VPC 專線網段（CIDR_MATCH，預設待命停用） */
    public static final String SAMPLE_CORP_VPC_CIDR_RULE_ID = "pattern-sample-corp-vpc-cidr";

    /** 所有啟動預載之示範自訂正則規則主鍵集合 */
    public static final Set<String> SAMPLE_PATTERN_RULE_IDS = Set.of(
            SAMPLE_STRIPE_RULE_ID,
            SAMPLE_JP_MY_NUMBER_RULE_ID,
            SAMPLE_EU_IBAN_RULE_ID,
            SAMPLE_CORP_VPC_CIDR_RULE_ID
    );

    private final PolicyJpaRepository policyJpaRepository;
    private final PolicyRuleJpaRepository policyRuleJpaRepository;
    private final PatternRuleJpaRepository patternRuleJpaRepository;

    /**
     * 建立示範資料初始化器。
     *
     * @param policyJpaRepository      防護策略 JPA 儲存庫
     * @param policyRuleJpaRepository  策略規則明細 JPA 儲存庫
     * @param patternRuleJpaRepository 全域 L1 正則規則 JPA 儲存庫
     */
    public DlpSampleDataInitializer(
            PolicyJpaRepository policyJpaRepository,
            PolicyRuleJpaRepository policyRuleJpaRepository,
            PatternRuleJpaRepository patternRuleJpaRepository
    ) {
        this.policyJpaRepository = Objects.requireNonNull(policyJpaRepository, "policyJpaRepository must not be null");
        this.policyRuleJpaRepository = Objects.requireNonNull(
                policyRuleJpaRepository, "policyRuleJpaRepository must not be null");
        this.patternRuleJpaRepository = Objects.requireNonNull(
                patternRuleJpaRepository, "patternRuleJpaRepository must not be null");
    }

    /**
     * 啟動時冪等寫入情境測試用之示範防護策略、策略規則明細與自訂正則規則範本。
     *
     * @param args 應用啟動參數
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Instant now = Instant.now();
        seedAiStrictPolicy(now);
        seedInternalAuditPolicy(now);
        seedDefaultPolicyRules(now);
        int seededSamplePatterns = seedSampleCustomPatternRules(now);
        log.info(
                "[DLP-INIT] Sample data initialization completed: newlySeededSamplePatternRules={} (standby/disabled)",
                seededSamplePatterns
        );
    }

    private void seedAiStrictPolicy(Instant now) {
        if (policyJpaRepository.existsById(AI_STRICT_POLICY_ID)) {
            return;
        }
        PolicyEntity aiStrict = PolicyEntity.create(
                AI_STRICT_POLICY_ID,
                "ai-assistant-strict-dlp",
                "AI 對話視窗嚴格防護策略：低門檻全遮蔽與高敏直接阻斷，防範機密外流至外部模型",
                true,
                false,
                List.of(
                        SensitivityType.TW_NATIONAL_ID.name(),
                        SensitivityType.TW_RESIDENT_CERTIFICATE.name(),
                        SensitivityType.TW_UNIFIED_BUSINESS_NO.name(),
                        SensitivityType.TW_MOBILE_PHONE.name(),
                        SensitivityType.CREDIT_CARD.name(),
                        SensitivityType.EMAIL.name(),
                        SensitivityType.INTERNAL_IP.name(),
                        SensitivityType.API_KEY.name(),
                        SensitivityType.JWT_TOKEN.name(),
                        SensitivityType.PRIVATE_KEY.name(),
                        SensitivityType.CONNECTION_STRING.name()
                ),
                0.30,
                0.50,
                0.75,
                DispositionAction.MASK.name(),
                MaskingMode.FULL_REDACT.name(),
                now
        );
        policyJpaRepository.saveAndFlush(aiStrict);
    }

    private void seedInternalAuditPolicy(Instant now) {
        if (policyJpaRepository.existsById(INTERNAL_AUDIT_POLICY_ID)) {
            return;
        }
        PolicyEntity internalAudit = PolicyEntity.create(
                INTERNAL_AUDIT_POLICY_ID,
                "internal-audit-hash-dlp",
                "內網導入觀察期策略：中低風險僅紀錄稽核、高風險改採不可逆雜湊替換以降低業務中斷",
                true,
                false,
                List.of(
                        SensitivityType.TW_NATIONAL_ID.name(),
                        SensitivityType.TW_UNIFIED_BUSINESS_NO.name(),
                        SensitivityType.TW_MOBILE_PHONE.name(),
                        SensitivityType.CREDIT_CARD.name(),
                        SensitivityType.EMAIL.name(),
                        SensitivityType.API_KEY.name()
                ),
                0.40,
                0.85,
                1.00,
                DispositionAction.MASK.name(),
                MaskingMode.ONE_WAY_HASH.name(),
                now
        );
        policyJpaRepository.saveAndFlush(internalAudit);
    }

    private void seedDefaultPolicyRules(Instant now) {
        // 示範策略級規則覆寫掛載於 policy-ai-strict（AI 對話嚴格策略），
        // 保持 policy-default-tw 預設零覆寫以完整沿用全域 dlp_pattern_rule（含動態新增之跨國／多雲規則）
        seedRuleIfAbsent(
                "rule-ai-strict-tw-id",
                AI_STRICT_POLICY_ID,
                SensitivityType.TW_NATIONAL_ID.name(),
                0.50,
                0.45,
                List.of("身分證", "身分證字號", "身份證", "國民身分證", "id", "national id", "roc id"),
                0.05,
                now
        );
        seedRuleIfAbsent(
                "rule-ai-strict-tw-ubn",
                AI_STRICT_POLICY_ID,
                SensitivityType.TW_UNIFIED_BUSINESS_NO.name(),
                0.45,
                0.35,
                List.of("統編", "統一編號", "營利事業", "發票", "tax id", "ubn", "gui"),
                0.20,
                now
        );
        seedRuleIfAbsent(
                "rule-ai-strict-credit-card",
                AI_STRICT_POLICY_ID,
                SensitivityType.CREDIT_CARD.name(),
                0.50,
                0.45,
                List.of("信用卡", "卡號", "刷卡", "visa", "mastercard", "jcb", "credit card", "card"),
                0.05,
                now
        );
        seedRuleIfAbsent(
                "rule-ai-strict-api-key",
                AI_STRICT_POLICY_ID,
                SensitivityType.API_KEY.name(),
                0.60,
                0.35,
                List.of("api", "key", "token", "secret", "金鑰", "密鑰", "憑證"),
                0.05,
                now
        );
    }

    private void seedRuleIfAbsent(
            String ruleId,
            String policyId,
            String sensitivityType,
            double baseScore,
            double validationBoostScore,
            List<String> contextKeywords,
            double contextBoostScore,
            Instant now
    ) {
        if (policyRuleJpaRepository.existsById(ruleId)) {
            return;
        }
        PolicyRuleEntity rule = PolicyRuleEntity.create(
                ruleId,
                policyId,
                sensitivityType,
                true,
                baseScore,
                validationBoostScore,
                contextKeywords,
                contextBoostScore,
                now
        );
        policyRuleJpaRepository.saveAndFlush(rule);
    }

    /**
     * 冪等預載 4 筆示範自訂 L1 正則規則範本（涵蓋 SHANNON_ENTROPY、WEIGHTED_MODULO、MOD97_IBAN、CIDR_MATCH）。
     * <p>
     * 預設皆以 {@code enabled = false}（待命範本）落盤，不影響既有台灣預設掃描結果；
     * 維運人員可於 H2 Console 或 Swagger UI（{@code GET /api/v1/dlp/pattern-rules}）直接參考配置格式，
     * 或透過 {@code PUT /api/v1/dlp/pattern-rules/{ruleId}} 將 {@code enabled} 改為 {@code true} 立即熱重載生效。
     */
    private int seedSampleCustomPatternRules(Instant now) {
        int count = 0;
        // 1. 示範 SHANNON_ENTROPY：Stripe Live Secret Key（高熵雲端憑證）
        count += seedPatternRuleIfAbsent(
                SAMPLE_STRIPE_RULE_ID,
                "SAMPLE_STRIPE_LIVE_KEY",
                "GLOBAL",
                "CLOUD_SECRET",
                SensitivityType.API_KEY,
                "\\bsk_live_[0-9A-Za-z]{24,}\\b",
                ShannonEntropyValidatorStrategy.CODE,
                Map.of(ShannonEntropyValidatorStrategy.KEY_MIN_ENTROPY, 3.3),
                0.55,
                0.35,
                0.10,
                List.of("stripe", "secret", "金鑰", "api"),
                now
        );
        // 2. 示範 WEIGHTED_MODULO：日本 12 碼 My Number（純 JSON 權重與模數設定）
        count += seedPatternRuleIfAbsent(
                SAMPLE_JP_MY_NUMBER_RULE_ID,
                "SAMPLE_JP_MY_NUMBER",
                "JP",
                "PII",
                SensitivityType.TW_NATIONAL_ID,
                "\\b\\d{12}\\b",
                WeightedModuloValidatorStrategy.CODE,
                Map.of(
                        WeightedModuloValidatorStrategy.KEY_WEIGHTS, List.of(6, 5, 4, 3, 2, 7, 6, 5, 4, 3, 2),
                        WeightedModuloValidatorStrategy.KEY_MODULO, 11,
                        WeightedModuloValidatorStrategy.KEY_CHECK_DIGIT_MODE, "COMPLEMENT_OR_ZERO_IF_GE_10",
                        WeightedModuloValidatorStrategy.KEY_STRIP_NON_DIGITS, true
                ),
                0.50,
                0.45,
                0.05,
                List.of("マイナンバー", "個人番号", "my number"),
                now
        );
        // 3. 示範 MOD97_IBAN：歐盟德國／法國 IBAN 銀行帳號（ISO 7064 Mod 97-10）
        count += seedPatternRuleIfAbsent(
                SAMPLE_EU_IBAN_RULE_ID,
                "SAMPLE_EU_IBAN",
                "EU",
                "FINANCE",
                SensitivityType.CREDIT_CARD,
                "\\b(?:DE|FR)\\d{2}[A-Z0-9]{11,30}\\b",
                Mod97IbanValidatorStrategy.CODE,
                Map.of(
                        Mod97IbanValidatorStrategy.KEY_ALLOWED_COUNTRIES, List.of("DE", "FR"),
                        Mod97IbanValidatorStrategy.KEY_MIN_LENGTH, 15,
                        Mod97IbanValidatorStrategy.KEY_MAX_LENGTH, 34
                ),
                0.50,
                0.45,
                0.05,
                List.of("iban", "bank", "account", "帳戶"),
                now
        );
        // 4. 示範 CIDR_MATCH：企業 CGNAT／雲端 VPC 專線網段（100.64.0.0/10）
        count += seedPatternRuleIfAbsent(
                SAMPLE_CORP_VPC_CIDR_RULE_ID,
                "SAMPLE_CORP_VPC_CIDR",
                "GLOBAL",
                "INFRA",
                SensitivityType.INTERNAL_IP,
                "\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b",
                CidrMatchValidatorStrategy.CODE,
                Map.of(CidrMatchValidatorStrategy.KEY_CIDRS, List.of("100.64.0.0/10")),
                0.55,
                0.35,
                0.10,
                List.of("vpc", "cgnat", "專線", "內網"),
                now
        );
        return count;
    }

    private int seedPatternRuleIfAbsent(
            String ruleId,
            String ruleCode,
            String region,
            String category,
            SensitivityType sensitivityType,
            String regexPattern,
            String validatorType,
            Map<String, Object> validatorConfig,
            double baseScore,
            double validationBoostScore,
            double contextBoostScore,
            List<String> contextKeywords,
            Instant now
    ) {
        if (patternRuleJpaRepository.existsById(ruleId)
                || patternRuleJpaRepository.existsByRuleCode(ruleCode)) {
            return 0;
        }
        PatternRuleEntity entity = PatternRuleEntity.create(
                ruleId,
                ruleCode,
                region,
                category,
                sensitivityType.name(),
                regexPattern,
                validatorType,
                validatorConfig,
                baseScore,
                validationBoostScore,
                contextBoostScore,
                contextKeywords,
                false,
                false,
                now
        );
        patternRuleJpaRepository.saveAndFlush(entity);
        return 1;
    }
}
