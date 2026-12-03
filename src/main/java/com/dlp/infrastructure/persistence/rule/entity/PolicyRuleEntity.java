package com.dlp.infrastructure.persistence.rule.entity;

import com.dlp.infrastructure.persistence.converter.StringListJsonConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * DLP 防護策略規則明細持久化實體 — 充血模型（對應資料表：{@code dlp_policy_rule}）。
 * <p>
 * 封裝個別機敏資料分類之三段式防誤報計分參數（格式初篩基礎分、演算法驗證加權、上下文關鍵字加權）
 * 與計分計算行為，透過 {@code policyId} 邏輯對應 {@code dlp_policy}（不建立 ORM 物件關聯綁定）。
 * 本類別移除所有公開 Setter，僅透過具備業務語意的行為方法異動狀態。
 */
@Entity
@Table(name = "dlp_policy_rule", uniqueConstraints = {
        @UniqueConstraint(name = "uk_dlp_policy_rule_policy_type", columnNames = { "policy_id", "sensitivity_type" })
})
public class PolicyRuleEntity {

    /** 規則唯一識別碼（主鍵） */
    @Id
    @Column(name = "rule_id", nullable = false, length = 64)
    private String ruleId;

    /** 所屬防護策略識別碼（關聯 {@code dlp_policy.policy_id}） */
    @Column(name = "policy_id", nullable = false, length = 64)
    private String policyId;

    /** 對應之機敏資料分類代碼（對應 {@code SensitivityType} 列舉名稱） */
    @Column(name = "sensitivity_type", nullable = false, length = 64)
    private String sensitivityType;

    /** 該條規則是否啟用 */
    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    /** 格式初篩命中時給予的基礎信心分數（0.0 ~ 1.0） */
    @Column(name = "base_score", nullable = false)
    private double baseScore;

    /** 演算法校驗（如檢核碼／Luhn／資訊熵）通過後的加權分數 */
    @Column(name = "validation_boost_score", nullable = false)
    private double validationBoostScore;

    /** 上下文視窗內出現時可加權的關聯關鍵字清單（以 JSON 陣列格式儲存） */
    @Convert(converter = StringListJsonConverter.class)
    @Column(name = "context_keywords", nullable = false, length = 2000)
    private List<String> contextKeywords = new ArrayList<>();

    /** 命中上下文關鍵字時的加權分數 */
    @Column(name = "context_boost_score", nullable = false)
    private double contextBoostScore;

    /** 規則建立時間 */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** 規則最後更新時間 */
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * JPA 規範必要之無參數建構子。
     */
    protected PolicyRuleEntity() {
    }

    private PolicyRuleEntity(
            String ruleId,
            String policyId,
            String sensitivityType,
            boolean enabled,
            double baseScore,
            double validationBoostScore,
            List<String> contextKeywords,
            double contextBoostScore,
            Instant createdAt,
            Instant updatedAt) {
        this.ruleId = ruleId;
        this.policyId = policyId;
        this.sensitivityType = sensitivityType;
        this.enabled = enabled;
        this.baseScore = baseScore;
        this.validationBoostScore = validationBoostScore;
        this.contextKeywords = contextKeywords;
        this.contextBoostScore = contextBoostScore;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 建立新的策略規則明細實體並強制驗證不變條件。
     *
     * @param ruleId               規則唯一識別碼（不可空白）
     * @param policyId             所屬策略識別碼（不可空白）
     * @param sensitivityType      機敏資料分類代碼（不可空白）
     * @param enabled              是否啟用
     * @param baseScore            格式初篩基礎分數（0.0 ~ 1.0）
     * @param validationBoostScore 演算法驗證通過加權分數（0.0 ~ 1.0）
     * @param contextKeywords      上下文關聯關鍵字清單（自動去重與去除空白）
     * @param contextBoostScore    上下文命中加權分數（0.0 ~ 1.0）
     * @param now                  建立時間（不可為 null）
     * @return 驗證通過之規則明細實體
     * @throws IllegalArgumentException 當任何欄位或分數範圍不合法時拋出
     */
    public static PolicyRuleEntity create(
            String ruleId,
            String policyId,
            String sensitivityType,
            boolean enabled,
            double baseScore,
            double validationBoostScore,
            List<String> contextKeywords,
            double contextBoostScore,
            Instant now) {
        requireNonBlank(ruleId, "ruleId");
        requireNonBlank(policyId, "policyId");
        requireNonBlank(sensitivityType, "sensitivityType");
        Objects.requireNonNull(now, "now must not be null");
        validateScoreRange(baseScore, "baseScore");
        validateScoreRange(validationBoostScore, "validationBoostScore");
        validateScoreRange(contextBoostScore, "contextBoostScore");

        return new PolicyRuleEntity(
                ruleId.trim(),
                policyId.trim(),
                sensitivityType.trim(),
                enabled,
                baseScore,
                validationBoostScore,
                sanitizeDistinctList(contextKeywords),
                contextBoostScore,
                now,
                now);
    }

    /**
     * 調整三段式防誤報計分權重。
     *
     * @param baseScore            格式初篩基礎分數（0.0 ~ 1.0）
     * @param validationBoostScore 演算法驗證通過加權分數（0.0 ~ 1.0）
     * @param contextBoostScore    上下文命中加權分數（0.0 ~ 1.0）
     * @param updatedAt            異動時間
     */
    public void updateScoring(
            double baseScore,
            double validationBoostScore,
            double contextBoostScore,
            Instant updatedAt) {
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        validateScoreRange(baseScore, "baseScore");
        validateScoreRange(validationBoostScore, "validationBoostScore");
        validateScoreRange(contextBoostScore, "contextBoostScore");

        this.baseScore = baseScore;
        this.validationBoostScore = validationBoostScore;
        this.contextBoostScore = contextBoostScore;
        this.updatedAt = updatedAt;
    }

    /**
     * 整批替換上下文關聯關鍵字清單。
     *
     * @param keywords  新的上下文關鍵字清單
     * @param updatedAt 異動時間
     */
    public void replaceContextKeywords(List<String> keywords, Instant updatedAt) {
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        this.contextKeywords = sanitizeDistinctList(keywords);
        this.updatedAt = updatedAt;
    }

    /**
     * 新增單一上下文關聯關鍵字（若已存在則忽略重複）。
     *
     * @param keyword   上下文關鍵字
     * @param updatedAt 異動時間
     */
    public void addContextKeyword(String keyword, Instant updatedAt) {
        requireNonBlank(keyword, "keyword");
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        String normalized = keyword.trim();
        if (!this.contextKeywords.contains(normalized)) {
            this.contextKeywords.add(normalized);
            this.updatedAt = updatedAt;
        }
    }

    /**
     * 移除指定上下文關聯關鍵字。
     *
     * @param keyword   上下文關鍵字
     * @param updatedAt 異動時間
     */
    public void removeContextKeyword(String keyword, Instant updatedAt) {
        requireNonBlank(keyword, "keyword");
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        if (this.contextKeywords.remove(keyword.trim())) {
            this.updatedAt = updatedAt;
        }
    }

    /**
     * 啟用此條偵測規則。
     *
     * @param updatedAt 異動時間
     */
    public void enable(Instant updatedAt) {
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        this.enabled = true;
        this.updatedAt = updatedAt;
    }

    /**
     * 停用此條偵測規則。
     *
     * @param updatedAt 異動時間
     */
    public void disable(Instant updatedAt) {
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        this.enabled = false;
        this.updatedAt = updatedAt;
    }

    /**
     * 依三段式防誤報模型計算本次命中的綜合信心分數（上限封頂 1.0）。
     * <p>
     * 若規則停用則固定回傳 {@code 0.0}；啟用時以 {@code baseScore} 為起點，
     * 視演算法校驗通過與上下文視窗命中情形累加加權分數並封頂於 {@code 1.0}。
     *
     * @param validationPassed 演算法校驗（檢核碼／Luhn／資訊熵）是否通過
     * @param contextMatched   上下文視窗是否命中任一關聯關鍵字
     * @return 綜合信心分數（0.0 ~ 1.0）
     */
    public double calculateScore(boolean validationPassed, boolean contextMatched) {
        if (!this.enabled) {
            return 0.0;
        }
        double score = this.baseScore;
        if (validationPassed) {
            score += this.validationBoostScore;
        }
        if (contextMatched) {
            score += this.contextBoostScore;
        }
        return Math.min(1.0, score);
    }

    /**
     * 取得規則唯一識別碼。
     *
     * @return 規則唯一識別碼
     */
    public String getRuleId() {
        return ruleId;
    }

    /**
     * 取得所屬防護策略識別碼。
     *
     * @return 防護策略識別碼
     */
    public String getPolicyId() {
        return policyId;
    }

    /**
     * 取得機敏資料分類代碼。
     *
     * @return 機敏資料分類代碼
     */
    public String getSensitivityType() {
        return sensitivityType;
    }

    /**
     * 取得規則是否啟用。
     *
     * @return {@code true} 表示啟用
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 取得格式初篩基礎分數。
     *
     * @return 初篩基礎分數
     */
    public double getBaseScore() {
        return baseScore;
    }

    /**
     * 取得演算法驗證通過加權分數。
     *
     * @return 演算法驗證加權分數
     */
    public double getValidationBoostScore() {
        return validationBoostScore;
    }

    /**
     * 取得上下文關聯關鍵字唯讀清單。
     *
     * @return 不可變之上下文關鍵字清單
     */
    public List<String> getContextKeywords() {
        return Collections.unmodifiableList(contextKeywords);
    }

    /**
     * 取得上下文關鍵字命中加權分數。
     *
     * @return 上下文加權分數
     */
    public double getContextBoostScore() {
        return contextBoostScore;
    }

    /**
     * 取得規則建立時間。
     *
     * @return 建立時間
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * 取得規則最後更新時間。
     *
     * @return 最後更新時間
     */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    private static void validateScoreRange(double score, String fieldName) {
        if (Double.isNaN(score) || score < 0.0 || score > 1.0) {
            throw new IllegalArgumentException(fieldName + " must be between 0.0 and 1.0");
        }
    }

    private static void requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
    }

    private static List<String> sanitizeDistinctList(List<String> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>();
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String item : source) {
            if (item != null && !item.isBlank()) {
                unique.add(item.trim());
            }
        }
        return new ArrayList<>(unique);
    }
}
