package com.dlp.config.config;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.persistence.policy.entity.PolicyEntity;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 預設 DLP 防護策略啟動初始化配置（Configuration Layer）。
 * <p>
 * 應用啟動時檢查資料庫是否已存在預設啟用之防護策略；若尚未存在，則自動建立涵蓋台灣常見個資、
 * 企業統編、金融卡號與開發憑證的預設策略（{@code policy-default-tw}），確保模組開箱即可運作。
 */
@Configuration
public class DlpDefaultPolicyConfig {

    /** 系統預設防護策略識別碼 */
    public static final String DEFAULT_POLICY_ID = "policy-default-tw";

    /** 系統預設防護策略名稱 */
    public static final String DEFAULT_POLICY_NAME = "default-tw-dlp";

    /**
     * 註冊預設防護策略初始化執行器。
     *
     * @param policyJpaRepository 防護策略持久化儲存庫
     * @return 啟動初始化 {@link ApplicationRunner}
     */
    @Bean
    public ApplicationRunner dlpDefaultPolicyInitializer(PolicyJpaRepository policyJpaRepository) {
        return args -> {
            if (policyJpaRepository.findFirstByDefaultPolicyTrueAndEnabledTrue().isPresent()
                    || policyJpaRepository.existsById(DEFAULT_POLICY_ID)) {
                return;
            }
            List<String> defaultTypes = List.of(
                    SensitivityType.TW_NATIONAL_ID.name(),
                    SensitivityType.TW_RESIDENT_CERTIFICATE.name(),
                    SensitivityType.TW_UNIFIED_BUSINESS_NO.name(),
                    SensitivityType.TW_MOBILE_PHONE.name(),
                    SensitivityType.TW_LANDLINE_PHONE.name(),
                    SensitivityType.CREDIT_CARD.name(),
                    SensitivityType.EMAIL.name(),
                    SensitivityType.INTERNAL_IP.name(),
                    SensitivityType.API_KEY.name(),
                    SensitivityType.JWT_TOKEN.name(),
                    SensitivityType.PRIVATE_KEY.name(),
                    SensitivityType.CONNECTION_STRING.name()
            );
            PolicyEntity defaultPolicy = PolicyEntity.create(
                    DEFAULT_POLICY_ID,
                    DEFAULT_POLICY_NAME,
                    "台灣常見個資、企業統編、金融資訊與開發憑證預設防護策略",
                    true,
                    true,
                    defaultTypes,
                    0.4,
                    0.7,
                    0.9,
                    DispositionAction.MASK.name(),
                    MaskingMode.PARTIAL_MASK.name(),
                    Instant.now()
            );
            policyJpaRepository.saveAndFlush(defaultPolicy);
        };
    }
}
