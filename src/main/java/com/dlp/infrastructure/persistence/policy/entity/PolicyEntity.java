package com.dlp.infrastructure.persistence.policy.entity;

import com.dlp.infrastructure.persistence.converter.StringListJsonConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * DLP 防護策略持久化主表實體 — 充血模型（對應資料表：{@code dlp_policy}）。
 * <p>
 * 封裝防護策略之不變條件與核心商業行為（包含策略建立驗證、三段式風險門檻合法性檢核、
 * 啟停與預設策略狀態轉換、機敏偵測分類維護，以及依風險分數決策處置動作）。
 * 本類別移除所有公開 Setter，僅透過具備業務語意的行為方法異動狀態。
 */
@Entity
@Table(
    name = "dlp_policy",
    indexes = {
        @Index(name = "idx_dlp_policy_enabled_default", columnList = "enabled, default_policy")
    }
)
public class PolicyEntity {

    private static final String ACTION_ALLOW = "ALLOW";
    private static final String ACTION_AUDIT = "AUDIT";
    private static final String ACTION_MASK = "MASK";
    private static final String ACTION_DELEGATE_ENCRYPT = "DELEGATE_ENCRYPT";
    private static final String ACTION_BLOCK = "BLOCK";

    /**
     * 策略唯一識別碼（主鍵）
     */
    @Id
    @Column(name = "policy_id", nullable = false, length = 64)
    private String policyId;

    /**
     * 策略名稱（具業務辨識性，唯一約束）
     */
    @Column(name = "name", nullable = false, unique = true, length = 128)
    private String name;

    /**
     * 策略用途與適用情境說明
     */
    @Column(name = "description", length = 500)
    private String description;

    /**
     * 是否啟用此策略
     */
    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    /**
     * 是否為系統預設套用策略（當呼叫端未指定 policyId 時採用）
     */
    @Column(name = "default_policy", nullable = false)
    private boolean defaultPolicy;

    /**
     * 啟用偵測的機敏資料分類代碼清單（以 JSON 陣列格式儲存）
     */
    @Convert(converter = StringListJsonConverter.class)
    @Column(name = "enabled_sensitivity_types", nullable = false, length = 2000)
    private List<String> enabledSensitivityTypes = new ArrayList<>();

    /**
     * 觸發稽核告警（AUDIT）的最低信心分數閾值（0.0 ~ 1.0）
     */
    @Column(name = "audit_threshold", nullable = false)
    private double auditThreshold;

    /**
     * 觸發遮罩或委派加密（MASK / DELEGATE_ENCRYPT）的最低信心分數閾值（0.0 ~ 1.0）
     */
    @Column(name = "mask_threshold", nullable = false)
    private double maskThreshold;

    /**
     * 觸發阻斷（BLOCK）的最低信心分數閾值（0.0 ~ 1.0）
     */
    @Column(name = "block_threshold", nullable = false)
    private double blockThreshold;

    /**
     * 預設處置動作代碼（對應 {@code DispositionAction} 列舉名稱）
     */
    @Column(name = "default_action", nullable = false, length = 32)
    private String defaultAction;

    /**
     * 無金鑰不可逆遮罩模式代碼（對應 {@code MaskingMode} 列舉名稱）
     */
    @Column(name = "masking_mode", nullable = false, length = 32)
    private String maskingMode;

    /**
     * 策略建立時間
     */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * 策略最後更新時間
     */
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * JPA 規範必要之無參數建構子。
     */
    protected PolicyEntity() {
    }

    private PolicyEntity(
        String policyId,
        String name,
        String description,
        boolean enabled,
        boolean defaultPolicy,
        List<String> enabledSensitivityTypes,
        double auditThreshold,
        double maskThreshold,
        double blockThreshold,
        String defaultAction,
        String maskingMode,
        Instant createdAt,
        Instant updatedAt
    ) {
        this.policyId = policyId;
        this.name = name;
        this.description = description;
        this.enabled = enabled;
        this.defaultPolicy = defaultPolicy;
        this.enabledSensitivityTypes = enabledSensitivityTypes;
        this.auditThreshold = auditThreshold;
        this.maskThreshold = maskThreshold;
        this.blockThreshold = blockThreshold;
        this.defaultAction = defaultAction;
        this.maskingMode = maskingMode;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 建立新的 DLP 防護策略實體並強制驗證所有領域不變條件。
     *
     * @param policyId                策略唯一識別碼（不可空白）
     * @param name                    策略名稱（不可空白）
     * @param description             策略說明
     * @param enabled                 是否啟用
     * @param defaultPolicy           是否為系統預設策略（僅啟用中策略可設為預設）
     * @param enabledSensitivityTypes 啟用偵測的機敏資料類型代碼清單（會自動過濾重複）
     * @param auditThreshold          告警閾值（0.0 ~ 1.0）
     * @param maskThreshold           遮罩／加密閾值（需大於等於告警閾值）
     * @param blockThreshold          阻斷閾值（需大於等於遮罩閾值）
     * @param defaultAction           預設處置動作代碼（不可空白）
     * @param maskingMode             遮罩模式代碼（不可空白）
     * @param now                     建立時間（不可為 null）
     * @return 驗證通過的新建防護策略實體
     * @throws IllegalArgumentException 當任何不變條件檢核失敗時拋出
     */
    public static PolicyEntity create(
        String policyId,
        String name,
        String description,
        boolean enabled,
        boolean defaultPolicy,
        List<String> enabledSensitivityTypes,
        double auditThreshold,
        double maskThreshold,
        double blockThreshold,
        String defaultAction,
        String maskingMode,
        Instant now
    ) {
        requireNonBlank(policyId, "policyId");
        requireNonBlank(name, "name");
        requireNonBlank(defaultAction, "defaultAction");
        requireNonBlank(maskingMode, "maskingMode");
        Objects.requireNonNull(now, "now must not be null");
        validateThresholds(auditThreshold, maskThreshold, blockThreshold);
        if (defaultPolicy && !enabled) {
            throw new IllegalArgumentException("Disabled policy cannot be marked as default");
        }
        List<String> sanitizedTypes = sanitizeDistinctList(enabledSensitivityTypes);
        return new PolicyEntity(
            policyId.trim(),
            name.trim(),
            description == null ? "" : description.trim(),
            enabled,
            defaultPolicy,
            sanitizedTypes,
            auditThreshold,
            maskThreshold,
            blockThreshold,
            defaultAction.trim(),
            maskingMode.trim(),
            now,
            now
        );
    }

    /**
     * 更新防護策略的核心設定並重新檢核所有不變條件。
     *
     * @param name                    更新後策略名稱
     * @param description             更新後策略說明
     * @param enabledSensitivityTypes 更新後啟用的機敏分類清單
     * @param auditThreshold          更新後告警閾值
     * @param maskThreshold           更新後遮罩／加密閾值
     * @param blockThreshold          更新後阻斷閾值
     * @param defaultAction           更新後預設處置動作代碼
     * @param maskingMode             更新後遮罩模式代碼
     * @param updatedAt               異動時間
     */
    public void updateConfiguration(
        String name,
        String description,
        List<String> enabledSensitivityTypes,
        double auditThreshold,
        double maskThreshold,
        double blockThreshold,
        String defaultAction,
        String maskingMode,
        Instant updatedAt
    ) {
        requireNonBlank(name, "name");
        requireNonBlank(defaultAction, "defaultAction");
        requireNonBlank(maskingMode, "maskingMode");
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        validateThresholds(auditThreshold, maskThreshold, blockThreshold);

        this.name = name.trim();
        this.description = description == null ? "" : description.trim();
        this.enabledSensitivityTypes = sanitizeDistinctList(enabledSensitivityTypes);
        this.auditThreshold = auditThreshold;
        this.maskThreshold = maskThreshold;
        this.blockThreshold = blockThreshold;
        this.defaultAction = defaultAction.trim();
        this.maskingMode = maskingMode.trim();
        this.updatedAt = updatedAt;
    }

    /**
     * 啟用此防護策略。
     *
     * @param updatedAt 異動時間
     */
    public void enable(Instant updatedAt) {
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        this.enabled = true;
        this.updatedAt = updatedAt;
    }

    /**
     * 停用此防護策略；若原為系統預設策略，將一併解除預設旗標以維持狀態一致。
     *
     * @param updatedAt 異動時間
     */
    public void disable(Instant updatedAt) {
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        this.enabled = false;
        this.defaultPolicy = false;
        this.updatedAt = updatedAt;
    }

    /**
     * 將此策略標記為系統預設策略。
     *
     * @param updatedAt 異動時間
     * @throws IllegalStateException 當策略目前為停用狀態時拋出
     */
    public void markAsDefault(Instant updatedAt) {
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        if (!this.enabled) {
            throw new IllegalStateException("Cannot mark a disabled policy as default: " + this.policyId);
        }
        this.defaultPolicy = true;
        this.updatedAt = updatedAt;
    }

    /**
     * 解除此策略之系統預設旗標。
     *
     * @param updatedAt 異動時間
     */
    public void unmarkAsDefault(Instant updatedAt) {
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        this.defaultPolicy = false;
        this.updatedAt = updatedAt;
    }

    /**
     * 於此策略中啟用單一機敏資料分類（若已存在則忽略重複）。
     *
     * @param sensitivityType 機敏資料分類代碼
     * @param updatedAt       異動時間
     */
    public void enableSensitivityType(String sensitivityType, Instant updatedAt) {
        requireNonBlank(sensitivityType, "sensitivityType");
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        String normalized = sensitivityType.trim();
        if (!this.enabledSensitivityTypes.contains(normalized)) {
            this.enabledSensitivityTypes.add(normalized);
            this.updatedAt = updatedAt;
        }
    }

    /**
     * 於此策略中停用並移除指定機敏資料分類。
     *
     * @param sensitivityType 機敏資料分類代碼
     * @param updatedAt       異動時間
     */
    public void disableSensitivityType(String sensitivityType, Instant updatedAt) {
        requireNonBlank(sensitivityType, "sensitivityType");
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        if (this.enabledSensitivityTypes.remove(sensitivityType.trim())) {
            this.updatedAt = updatedAt;
        }
    }

    /**
     * 判斷此策略是否啟用指定機敏資料分類之偵測。
     *
     * @param sensitivityType 機敏資料分類代碼
     * @return {@code true} 表示該分類已啟用偵測
     */
    public boolean supportsSensitivityType(String sensitivityType) {
        if (sensitivityType == null || sensitivityType.isBlank()) {
            return false;
        }
        return this.enabled && this.enabledSensitivityTypes.contains(sensitivityType.trim());
    }

    /**
     * 依據最高偵測信心分數與本策略之三段風險門檻，計算最終處置動作代碼。
     * <p>
     * 若策略未啟用或分數低於 {@code auditThreshold}，回傳 {@code ALLOW}；
     * 達 {@code blockThreshold} 回傳 {@code BLOCK}；達 {@code maskThreshold} 則依預設動作決定
     * {@code DELEGATE_ENCRYPT} 或 {@code MASK}；介於告警與遮罩門檻之間則回傳 {@code AUDIT}。
     *
     * @param highestScore 本次掃描最高信心分數（0.0 ~ 1.0）
     * @return 最終處置動作代碼
     * @throws IllegalArgumentException 當分數超出 [0.0, 1.0] 範圍時拋出
     */
    public String decideDisposition(double highestScore) {
        validateScoreRange(highestScore, "highestScore");
        if (!this.enabled || highestScore < this.auditThreshold) {
            return ACTION_ALLOW;
        }
        if (highestScore >= this.blockThreshold) {
            return ACTION_BLOCK;
        }
        if (highestScore >= this.maskThreshold) {
            return ACTION_DELEGATE_ENCRYPT.equals(this.defaultAction)
                ? ACTION_DELEGATE_ENCRYPT
                : ACTION_MASK;
        }
        return ACTION_AUDIT;
    }

    /**
     * 取得策略唯一識別碼。
     *
     * @return 策略唯一識別碼
     */
    public String getPolicyId() {
        return policyId;
    }

    /**
     * 取得策略名稱。
     *
     * @return 策略名稱
     */
    public String getName() {
        return name;
    }

    /**
     * 取得策略說明。
     *
     * @return 策略說明
     */
    public String getDescription() {
        return description;
    }

    /**
     * 取得策略是否啟用。
     *
     * @return {@code true} 表示啟用
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 取得是否為系統預設策略。
     *
     * @return {@code true} 表示為預設策略
     */
    public boolean isDefaultPolicy() {
        return defaultPolicy;
    }

    /**
     * 取得啟用偵測的機敏資料類型代碼唯讀清單。
     *
     * @return 不可變之機敏資料類型代碼清單
     */
    public List<String> getEnabledSensitivityTypes() {
        return Collections.unmodifiableList(enabledSensitivityTypes);
    }

    /**
     * 取得稽核告警最低信心分數閾值。
     *
     * @return 告警閾值
     */
    public double getAuditThreshold() {
        return auditThreshold;
    }

    /**
     * 取得遮罩或委派加密最低信心分數閾值。
     *
     * @return 遮罩／加密閾值
     */
    public double getMaskThreshold() {
        return maskThreshold;
    }

    /**
     * 取得阻斷最低信心分數閾值。
     *
     * @return 阻斷閾值
     */
    public double getBlockThreshold() {
        return blockThreshold;
    }

    /**
     * 取得預設處置動作代碼。
     *
     * @return 預設處置動作代碼
     */
    public String getDefaultAction() {
        return defaultAction;
    }

    /**
     * 取得無金鑰不可逆遮罩模式代碼。
     *
     * @return 遮罩模式代碼
     */
    public String getMaskingMode() {
        return maskingMode;
    }

    /**
     * 取得策略建立時間。
     *
     * @return 建立時間
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * 取得策略最後更新時間。
     *
     * @return 最後更新時間
     */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    private static void validateThresholds(double auditThreshold, double maskThreshold, double blockThreshold) {
        validateScoreRange(auditThreshold, "auditThreshold");
        validateScoreRange(maskThreshold, "maskThreshold");
        validateScoreRange(blockThreshold, "blockThreshold");
        if (auditThreshold > maskThreshold || maskThreshold > blockThreshold) {
            throw new IllegalArgumentException(
                "Thresholds must satisfy auditThreshold <= maskThreshold <= blockThreshold");
        }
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
