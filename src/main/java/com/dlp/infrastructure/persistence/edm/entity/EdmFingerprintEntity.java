package com.dlp.infrastructure.persistence.edm.entity;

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
 * L1 企業精準名單（EDM）指紋持久化實體 — 充血模型（對應資料表：{@code dlp_edm_fingerprint}）。
 * <p>
 * 嚴守零明文落盤原則（Zero-Plaintext DB）：僅保存 64 碼小寫 Salted SHA-256 不可逆指紋、
 * 名單資料集分類、上游同步識別鍵與不可逆去敏提示片段，<strong>絕不保存任何原始個資明文或雜湊鹽值</strong>。
 * 本類別不提供公開 Setter，所有狀態異動均須透過 {@link #create} 與 {@link #updateMetadata}
 * 等具業務語意方法並強制檢核不變條件。
 */
@Entity
@Table(
        name = "dlp_edm_fingerprint",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_dlp_edm_fingerprint_hash", columnNames = { "fingerprint_hash" })
        },
        indexes = {
                @Index(name = "idx_dlp_edm_fingerprint_enabled_dataset", columnList = "enabled, dataset_name")
        }
)
public class EdmFingerprintEntity {

    /** 指紋條目唯一識別碼（主鍵） */
    @Id
    @Column(name = "fingerprint_id", nullable = false, length = 64)
    private String fingerprintId;

    /** 64 碼小寫 Salted SHA-256 單向不可逆指紋（唯一鍵） */
    @Column(name = "fingerprint_hash", nullable = false, length = 64)
    private String fingerprintHash;

    /** 所屬精準名單資料集分類（如 {@code VIP_CUSTOMERS}、{@code EXECUTIVE_EMAILS}） */
    @Column(name = "dataset_name", nullable = false, length = 64)
    private String datasetName;

    /** 選配之上游來源系統同步識別鍵（不含明文，供對帳或單向刪除用） */
    @Column(name = "external_ref_id", length = 128)
    private String externalRefId;

    /** 選配之不可逆去敏顯示提示（如 {@code A12****789}，供管理後台辨識但不具還原性） */
    @Column(name = "masked_hint", length = 64)
    private String maskedHint;

    /** 不含明文之管理與來源備註 */
    @Column(name = "description", nullable = false, length = 256)
    private String description;

    /** 是否為啟動種子預載指紋（預載指紋禁止硬刪除，應改以更新停用） */
    @Column(name = "built_in", nullable = false)
    private boolean builtIn;

    /** 啟停開關（停用後即自線上 {@code BloomFilter} 快照移除） */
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
    protected EdmFingerprintEntity() {
    }

    private EdmFingerprintEntity(
            String fingerprintId,
            String fingerprintHash,
            String datasetName,
            String externalRefId,
            String maskedHint,
            String description,
            boolean builtIn,
            boolean enabled,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.fingerprintId = fingerprintId;
        this.fingerprintHash = fingerprintHash;
        this.datasetName = datasetName;
        this.externalRefId = externalRefId;
        this.maskedHint = maskedHint;
        this.description = description;
        this.builtIn = builtIn;
        this.enabled = enabled;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 建立新的 EDM 指紋持久化實體並強制檢核 64 碼十六進位指紋格式與必要欄位。
     *
     * @param fingerprintId   指紋唯一識別碼（不可空白）
     * @param fingerprintHash 64 碼十六進位 Salted SHA-256 指紋（自動轉小寫並嚴格檢核）
     * @param datasetName     名單資料集分類（不可空白，自動轉大寫）
     * @param externalRefId   上游同步識別鍵（選填，空白轉 {@code null}）
     * @param maskedHint      不可逆去敏顯示提示（選填，空白轉 {@code null}）
     * @param description     管理備註（選填，{@code null} 轉空字串）
     * @param builtIn         是否為系統預載種子指紋
     * @param enabled         是否啟用
     * @param now             建立時間（不可為 {@code null}）
     * @return 驗證通過之 EDM 指紋持久化實體
     * @throws IllegalArgumentException 當指紋非合法 64 碼十六進位字串或必填欄位空白時拋出
     */
    public static EdmFingerprintEntity create(
            String fingerprintId,
            String fingerprintHash,
            String datasetName,
            String externalRefId,
            String maskedHint,
            String description,
            boolean builtIn,
            boolean enabled,
            Instant now
    ) {
        String safeId = requireNonBlank(fingerprintId, "fingerprintId");
        String safeHash = validateSha256Hex(fingerprintHash);
        String safeDataset = requireNonBlank(datasetName, "datasetName").toUpperCase(Locale.ROOT);
        Objects.requireNonNull(now, "now must not be null");

        return new EdmFingerprintEntity(
                safeId,
                safeHash,
                safeDataset,
                normalizeOptional(externalRefId),
                normalizeOptional(maskedHint),
                description == null ? "" : description.trim(),
                builtIn,
                enabled,
                now,
                now
        );
    }

    /**
     * 更新 EDM 指紋條目之資料集分類、外部識別鍵、去敏提示、備註與啟停狀態（指紋本體不可變）。
     *
     * @param datasetName   更新後資料集分類（不可空白，自動轉大寫）
     * @param externalRefId 更新後上游同步識別鍵（選填）
     * @param maskedHint    更新後不可逆去敏顯示提示（選填）
     * @param description   更新後管理備註（選填）
     * @param enabled       更新後啟停狀態
     * @param updatedAt     異動時間（不可為 {@code null}）
     */
    public void updateMetadata(
            String datasetName,
            String externalRefId,
            String maskedHint,
            String description,
            boolean enabled,
            Instant updatedAt
    ) {
        String safeDataset = requireNonBlank(datasetName, "datasetName").toUpperCase(Locale.ROOT);
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");

        this.datasetName = safeDataset;
        this.externalRefId = normalizeOptional(externalRefId);
        this.maskedHint = normalizeOptional(maskedHint);
        this.description = description == null ? "" : description.trim();
        this.enabled = enabled;
        this.updatedAt = updatedAt;
    }

    public String getFingerprintId() {
        return fingerprintId;
    }

    public String getFingerprintHash() {
        return fingerprintHash;
    }

    public String getDatasetName() {
        return datasetName;
    }

    public String getExternalRefId() {
        return externalRefId;
    }

    public String getMaskedHint() {
        return maskedHint;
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

    private static String validateSha256Hex(String rawHash) {
        String safe = requireNonBlank(rawHash, "fingerprintHash").toLowerCase(Locale.ROOT);
        if (safe.length() != 64) {
            throw new IllegalArgumentException("fingerprintHash must be 64 hex characters");
        }
        for (int i = 0; i < safe.length(); i++) {
            char ch = safe.charAt(i);
            boolean isHex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f');
            if (!isHex) {
                throw new IllegalArgumentException("fingerprintHash contains non-hex character");
            }
        }
        return safe;
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
        return value.trim();
    }

    private static String normalizeOptional(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
