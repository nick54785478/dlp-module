package com.dlp.infrastructure.persistence.patternrule.entity;

import com.dlp.infrastructure.persistence.converter.StringListJsonConverter;
import com.dlp.infrastructure.persistence.converter.StringObjectMapJsonConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 全域 L1 正則偵測規則定義持久化實體 — 充血模型（對應資料表：{@code dlp_pattern_rule}）。
 * <p>
 * 採 Function Configurable 設計：以開放式 {@code validator_type} 字串代碼搭配彈性 JSON 欄位
 * {@code validator_config}，免發版支援參數化通用驗證器（如 {@code WEIGHTED_MODULO}、{@code MOD97_IBAN}、
 * {@code CIDR_MATCH}、{@code SHANNON_ENTROPY}、{@code LUHN}）及宿主外掛驗證器。
 * 嚴禁公開 Setter，所有狀態異動皆透過具備業務語意的行為方法執行。
 */
@Entity
@Table(
        name = "dlp_pattern_rule",
        indexes = {
                @Index(name = "idx_dlp_pattern_rule_enabled_type", columnList = "enabled, sensitivity_type"),
                @Index(name = "idx_dlp_pattern_rule_region_cat", columnList = "region, category")
        }
)
public class PatternRuleEntity {

    @Id
    @Column(name = "rule_id", nullable = false, length = 64)
    private String ruleId;

    @Column(name = "rule_code", nullable = false, unique = true, length = 64)
    private String ruleCode;

    @Column(name = "region", nullable = false, length = 16)
    private String region;

    @Column(name = "category", nullable = false, length = 32)
    private String category;

    @Column(name = "sensitivity_type", nullable = false, length = 64)
    private String sensitivityType;

    @Column(name = "regex_pattern", nullable = false, length = 1000)
    private String regexPattern;

    /**
     * 第二段開放式驗證器代碼（對應 {@code PatternValidatorRegistry} 中任意內建或外掛策略代碼）
     */
    @Column(name = "validator_type", nullable = false, length = 64)
    private String validatorType;

    /**
     * 驗證器動態參數設定（JSON 物件格式，如 {@code {"minEntropy":3.2}} 或加權模數／CIDR 參數）
     */
    @Convert(converter = StringObjectMapJsonConverter.class)
    @Column(name = "validator_config", nullable = false, length = 2000)
    private Map<String, Object> validatorConfig = new LinkedHashMap<>();

    @Column(name = "base_score", nullable = false)
    private double baseScore;

    @Column(name = "validation_boost_score", nullable = false)
    private double validationBoostScore;

    @Column(name = "context_boost_score", nullable = false)
    private double contextBoostScore;

    @Convert(converter = StringListJsonConverter.class)
    @Column(name = "context_keywords", nullable = false, length = 2000)
    private List<String> contextKeywords = new ArrayList<>();

    @Column(name = "built_in", nullable = false)
    private boolean builtIn;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * 僅供 JPA 框架反射實例化使用之無參數建構子。
     */
    protected PatternRuleEntity() {
    }

    private PatternRuleEntity(
            String ruleId,
            String ruleCode,
            String region,
            String category,
            String sensitivityType,
            String regexPattern,
            String validatorType,
            Map<String, Object> validatorConfig,
            double baseScore,
            double validationBoostScore,
            double contextBoostScore,
            List<String> contextKeywords,
            boolean builtIn,
            boolean enabled,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.ruleId = ruleId;
        this.ruleCode = ruleCode;
        this.region = region;
        this.category = category;
        this.sensitivityType = sensitivityType;
        this.regexPattern = regexPattern;
        this.validatorType = validatorType;
        this.validatorConfig = new LinkedHashMap<>(validatorConfig);
        this.baseScore = baseScore;
        this.validationBoostScore = validationBoostScore;
        this.contextBoostScore = contextBoostScore;
        this.contextKeywords = new ArrayList<>(contextKeywords);
        this.builtIn = builtIn;
        this.enabled = enabled;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 建立新的 L1 正則偵測規則實體並驗證基礎不變條件。
     *
     * @param ruleId               規則唯一主鍵
     * @param ruleCode             唯一業務規則代碼
     * @param region               適用區域標籤
     * @param category             規則群組分類
     * @param sensitivityType      歸屬機敏大類代碼
     * @param regexPattern         Google RE2/J 正則表達式
     * @param validatorType        開放式驗證器代碼
     * @param validatorConfig      驗證器動態參數映射（可為 {@code null}）
     * @param baseScore            第一段基礎分數
     * @param validationBoostScore 第二段演算法校驗加分
     * @param contextBoostScore    第三段上下文視窗加分
     * @param contextKeywords      預設上下文關鍵字清單
     * @param builtIn              是否為系統預載內建規則
     * @param enabled              是否啟用
     * @param now                  建立時間戳記（UTC）
     * @return 通過驗證之正則規則實體
     */
    public static PatternRuleEntity create(
            String ruleId,
            String ruleCode,
            String region,
            String category,
            String sensitivityType,
            String regexPattern,
            String validatorType,
            Map<String, Object> validatorConfig,
            double baseScore,
            double validationBoostScore,
            double contextBoostScore,
            List<String> contextKeywords,
            boolean builtIn,
            boolean enabled,
            Instant now
    ) {
        String validId = requireNonBlank(ruleId, "ruleId");
        String validCode = requireNonBlank(ruleCode, "ruleCode").toUpperCase(Locale.ROOT);
        String validRegion = requireNonBlank(region, "region").toUpperCase(Locale.ROOT);
        String validCategory = requireNonBlank(category, "category").toUpperCase(Locale.ROOT);
        String validType = requireNonBlank(sensitivityType, "sensitivityType");
        String validRegex = requireNonBlank(regexPattern, "regexPattern");
        String validValidator = requireNonBlank(validatorType, "validatorType").toUpperCase(Locale.ROOT);
        validateScores(baseScore, validationBoostScore, contextBoostScore);
        Instant timestamp = Objects.requireNonNull(now, "now must not be null");

        return new PatternRuleEntity(
                validId,
                validCode,
                validRegion,
                validCategory,
                validType,
                validRegex,
                validValidator,
                sanitizeConfig(validatorConfig),
                baseScore,
                validationBoostScore,
                contextBoostScore,
                sanitizeKeywords(contextKeywords),
                builtIn,
                enabled,
                timestamp,
                timestamp
        );
    }

    /**
     * 更新既有規則之偵測設定與啟停狀態（保留原 {@code ruleId}、{@code ruleCode}、{@code builtIn} 與 {@code createdAt}）。
     */
    public void updateDefinition(
            String region,
            String category,
            String sensitivityType,
            String regexPattern,
            String validatorType,
            Map<String, Object> validatorConfig,
            double baseScore,
            double validationBoostScore,
            double contextBoostScore,
            List<String> contextKeywords,
            boolean enabled,
            Instant now
    ) {
        String validRegion = requireNonBlank(region, "region").toUpperCase(Locale.ROOT);
        String validCategory = requireNonBlank(category, "category").toUpperCase(Locale.ROOT);
        String validType = requireNonBlank(sensitivityType, "sensitivityType");
        String validRegex = requireNonBlank(regexPattern, "regexPattern");
        String validValidator = requireNonBlank(validatorType, "validatorType").toUpperCase(Locale.ROOT);
        validateScores(baseScore, validationBoostScore, contextBoostScore);
        Instant timestamp = Objects.requireNonNull(now, "now must not be null");

        this.region = validRegion;
        this.category = validCategory;
        this.sensitivityType = validType;
        this.regexPattern = validRegex;
        this.validatorType = validValidator;
        this.validatorConfig = new LinkedHashMap<>(sanitizeConfig(validatorConfig));
        this.baseScore = baseScore;
        this.validationBoostScore = validationBoostScore;
        this.contextBoostScore = contextBoostScore;
        this.contextKeywords = new ArrayList<>(sanitizeKeywords(contextKeywords));
        this.enabled = enabled;
        this.updatedAt = timestamp;
    }

    private static void validateScores(double baseScore, double validationBoostScore, double contextBoostScore) {
        validateUnitScore(baseScore, "baseScore");
        validateUnitScore(validationBoostScore, "validationBoostScore");
        validateUnitScore(contextBoostScore, "contextBoostScore");
    }

    private static void validateUnitScore(double score, String fieldName) {
        if (Double.isNaN(score) || score < 0.0 || score > 1.0) {
            throw new IllegalArgumentException(fieldName + " must be between 0.0 and 1.0");
        }
    }

    private static Map<String, Object> sanitizeConfig(Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return Map.of();
        }
        return new LinkedHashMap<>(config);
    }

    private static List<String> sanitizeKeywords(List<String> keywords) {
        if (keywords == null || keywords.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> deduplicated = new LinkedHashSet<>();
        for (String kw : keywords) {
            if (kw != null && !kw.isBlank()) {
                deduplicated.add(kw.trim());
            }
        }
        return List.copyOf(deduplicated);
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
        return value.trim();
    }

    public String getRuleId() {
        return ruleId;
    }

    public String getRuleCode() {
        return ruleCode;
    }

    public String getRegion() {
        return region;
    }

    public String getCategory() {
        return category;
    }

    public String getSensitivityType() {
        return sensitivityType;
    }

    public String getRegexPattern() {
        return regexPattern;
    }

    public String getValidatorType() {
        return validatorType;
    }

    public Map<String, Object> getValidatorConfig() {
        return Collections.unmodifiableMap(validatorConfig);
    }

    public double getBaseScore() {
        return baseScore;
    }

    public double getValidationBoostScore() {
        return validationBoostScore;
    }

    public double getContextBoostScore() {
        return contextBoostScore;
    }

    public List<String> getContextKeywords() {
        return Collections.unmodifiableList(contextKeywords);
    }

    public boolean isBuiltIn() {
        return builtIn;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
