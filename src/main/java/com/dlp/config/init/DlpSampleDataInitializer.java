package com.dlp.config.init;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.config.config.DlpDefaultPolicyConfig;
import com.dlp.infrastructure.persistence.policy.entity.PolicyEntity;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import com.dlp.infrastructure.persistence.rule.entity.PolicyRuleEntity;
import com.dlp.infrastructure.persistence.rule.repository.PolicyRuleJpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * DLP 情境測試示範資料初始化器（Configuration Layer - Init）。
 * <p>
 * 於應用啟動時以冪等（Idempotent）方式寫入多組具差異化防護門檻的測試策略與規則明細，
 * 搭配 {@link DlpDefaultPolicyConfig} 建立之預設策略，提供開箱即測的多情境驗收資料：
 * <ul>
 *   <li>{@code policy-default-tw}：標準台灣個資防護策略（0.4 / 0.7 / 0.9，部分遮罩）</li>
 *   <li>{@code policy-ai-strict}：AI 助手對話嚴格防護策略（0.3 / 0.5 / 0.75，全遮蔽／嚴格阻斷）</li>
 *   <li>{@code policy-internal-audit}：內網觀察期稽核策略（0.4 / 0.85 / 1.0，單向雜湊／低干擾稽核）</li>
 * </ul>
 */
@Component
@Order(20)
public class DlpSampleDataInitializer implements ApplicationRunner {

    /** AI 助手對話嚴格防護策略識別碼 */
    public static final String AI_STRICT_POLICY_ID = "policy-ai-strict";

    /** 內網觀察期稽核策略識別碼 */
    public static final String INTERNAL_AUDIT_POLICY_ID = "policy-internal-audit";

    private final PolicyJpaRepository policyJpaRepository;
    private final PolicyRuleJpaRepository policyRuleJpaRepository;

    /**
     * 建立示範資料初始化器。
     *
     * @param policyJpaRepository     防護策略 JPA 儲存庫
     * @param policyRuleJpaRepository 策略規則明細 JPA 儲存庫
     */
    public DlpSampleDataInitializer(
            PolicyJpaRepository policyJpaRepository,
            PolicyRuleJpaRepository policyRuleJpaRepository
    ) {
        this.policyJpaRepository = Objects.requireNonNull(policyJpaRepository, "policyJpaRepository must not be null");
        this.policyRuleJpaRepository = Objects.requireNonNull(
                policyRuleJpaRepository, "policyRuleJpaRepository must not be null");
    }

    /**
     * 啟動時冪等寫入情境測試用之示範防護策略與規則明細。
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
        seedRuleIfAbsent(
                "rule-default-tw-id",
                DlpDefaultPolicyConfig.DEFAULT_POLICY_ID,
                SensitivityType.TW_NATIONAL_ID.name(),
                0.40,
                0.40,
                List.of("身分證", "身分證字號", "國民身分證", "national id"),
                0.20,
                now
        );
        seedRuleIfAbsent(
                "rule-default-tw-ubn",
                DlpDefaultPolicyConfig.DEFAULT_POLICY_ID,
                SensitivityType.TW_UNIFIED_BUSINESS_NO.name(),
                0.30,
                0.30,
                List.of("統編", "統一編號", "營利事業", "發票", "tax id"),
                0.35,
                now
        );
        seedRuleIfAbsent(
                "rule-default-credit-card",
                DlpDefaultPolicyConfig.DEFAULT_POLICY_ID,
                SensitivityType.CREDIT_CARD.name(),
                0.40,
                0.40,
                List.of("信用卡", "卡號", "刷卡", "visa", "mastercard"),
                0.20,
                now
        );
        seedRuleIfAbsent(
                "rule-default-api-key",
                DlpDefaultPolicyConfig.DEFAULT_POLICY_ID,
                SensitivityType.API_KEY.name(),
                0.50,
                0.40,
                List.of("api", "key", "token", "secret", "金鑰", "密鑰"),
                0.10,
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
}
