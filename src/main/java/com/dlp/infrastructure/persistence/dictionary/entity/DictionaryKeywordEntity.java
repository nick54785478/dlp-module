package com.dlp.infrastructure.persistence.dictionary.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;

/**
 * L1 敏感詞典詞彙持久化實體 — 充血模型（對應資料表：{@code dlp_dictionary_keyword}）。
 * <p>
 * 儲存供 Aho-Corasick 多關鍵字自動機熱重載使用之企業機密等級標記、內部專案代號與敏感黑名單詞彙。
 * 透過 {@code normalized_keyword} 唯一鍵確保不分大小寫之詞彙唯一性；本類別不提供公開 Setter，
 * 所有狀態異動均須透過 {@link #create} 與 {@link #updateDefinition} 等具業務語意方法並強制檢核不變條件。
 */
@Entity
@Table(
        name = "dlp_dictionary_keyword",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_dlp_dictionary_normalized_keyword", columnNames = { "normalized_keyword" })
        },
        indexes = {
                @Index(name = "idx_dlp_dictionary_enabled_category", columnList = "enabled, category")
        }
)
public class DictionaryKeywordEntity {

    /** 詞彙唯一識別碼（主鍵） */
    @Id
    @Column(name = "keyword_id", nullable = false, length = 64)
    private String keywordId;

    /** 原始顯示詞彙（例如 {@code 極機密}、{@code Project-Orion}） */
    @Column(name = "keyword", nullable = false, length = 128)
    private String keyword;

    /** 去首尾空白並轉小寫後之唯一正規化鍵（防重複詞彙） */
    @Column(name = "normalized_keyword", nullable = false, length = 128)
    private String normalizedKeyword;

    /** 詞彙業務分類（如 {@code CLASSIFICATION}、{@code PROJECT_CODE}、{@code BLACKLIST}） */
    @Column(name = "category", nullable = false, length = 32)
    private String category;

    /** 命中該詞彙時賦予之信心分數（0.0 ~ 1.0） */
    @Column(name = "confidence_score", nullable = false)
    private double confidenceScore;

    /** 詞彙用途與維護說明 */
    @Column(name = "description", nullable = false, length = 256)
    private String description;

    /** 是否為系統啟動預載之內建詞彙（內建詞可停用或調分，禁止硬刪除） */
    @Column(name = "built_in", nullable = false)
    private boolean builtIn;

    /** 全域啟停開關（改為 {@code false} 即自線上自動機快照移除） */
    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    /** 建立時間（UTC） */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** 最後異動時間（UTC） */
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * JPA 規範必要之無參數建構子。
     */
    protected DictionaryKeywordEntity() {
    }

    private DictionaryKeywordEntity(
            String keywordId,
            String keyword,
            String normalizedKeyword,
            String category,
            double confidenceScore,
            String description,
            boolean builtIn,
            boolean enabled,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.keywordId = keywordId;
        this.keyword = keyword;
        this.normalizedKeyword = normalizedKeyword;
        this.category = category;
        this.confidenceScore = confidenceScore;
        this.description = description;
        this.builtIn = builtIn;
        this.enabled = enabled;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 建立新的敏感詞典詞彙實體並強制檢核所有業務不變條件。
     *
     * @param keywordId       詞彙唯一識別碼（不可空白）
     * @param keyword         原始敏感詞彙（不可空白）
     * @param category        業務分類代碼（不可空白，自動轉大寫）
     * @param confidenceScore 命中信心分數（0.0 ~ 1.0）
     * @param description     用途與維護說明（選填，null 轉空字串）
     * @param builtIn         是否為系統預載內建詞彙
     * @param enabled         是否啟用
     * @param now             建立時間（不可為 null）
     * @return 驗證通過之敏感詞彙持久化實體
     * @throws IllegalArgumentException 當欄位空白或分數超出範圍時拋出
     */
    public static DictionaryKeywordEntity create(
            String keywordId,
            String keyword,
            String category,
            double confidenceScore,
            String description,
            boolean builtIn,
            boolean enabled,
            Instant now
    ) {
        String safeId = requireNonBlank(keywordId, "keywordId");
        String safeKeyword = requireNonBlank(keyword, "keyword");
        String safeCategory = requireNonBlank(category, "category").toUpperCase(Locale.ROOT);
        validateScoreRange(confidenceScore);
        Objects.requireNonNull(now, "now must not be null");

        return new DictionaryKeywordEntity(
                safeId,
                safeKeyword,
                safeKeyword.toLowerCase(Locale.ROOT),
                safeCategory,
                confidenceScore,
                description == null ? "" : description.trim(),
                builtIn,
                enabled,
                now,
                now
        );
    }

    /**
     * 更新敏感詞彙之分類、信心分數、說明與啟停狀態。
     *
     * @param category        更新後分類代碼（不可空白，自動轉大寫）
     * @param confidenceScore 更新後信心分數（0.0 ~ 1.0）
     * @param description     更新後說明（選填）
     * @param enabled         更新後啟停狀態
     * @param updatedAt       異動時間（不可為 null）
     */
    public void updateDefinition(
            String category,
            double confidenceScore,
            String description,
            boolean enabled,
            Instant updatedAt
    ) {
        String safeCategory = requireNonBlank(category, "category").toUpperCase(Locale.ROOT);
        validateScoreRange(confidenceScore);
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");

        this.category = safeCategory;
        this.confidenceScore = confidenceScore;
        this.description = description == null ? "" : description.trim();
        this.enabled = enabled;
        this.updatedAt = updatedAt;
    }

    public String getKeywordId() {
        return keywordId;
    }

    public String getKeyword() {
        return keyword;
    }

    public String getNormalizedKeyword() {
        return normalizedKeyword;
    }

    public String getCategory() {
        return category;
    }

    public double getConfidenceScore() {
        return confidenceScore;
    }

    public String getDescription() {
        return description;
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

    private static void validateScoreRange(double score) {
        if (Double.isNaN(score) || score < 0.0 || score > 1.0) {
            throw new IllegalArgumentException("confidenceScore must be between 0.0 and 1.0");
        }
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
        return value.trim();
    }
}
