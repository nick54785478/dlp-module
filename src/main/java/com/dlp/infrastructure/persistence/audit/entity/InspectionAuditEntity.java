package com.dlp.infrastructure.persistence.audit.entity;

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
 * DLP 掃描檢查與去敏稽核主表實體 — 不可變充血模型（對應資料表：{@code dlp_inspection_audit}）。
 * <p>
 * 屬於 Append-only 稽核軌跡實體：建立時強制驗證所有不變條件，建立後不可修改歷史稽核內容，
 * 並提供風險判定與稽核查詢語意行為（如是否阻斷、是否需要資安關注、是否包含特定機敏分類）。
 * <p>
 * <strong>隱私安全硬性原則</strong>：本實體刻意不設計任何儲存「原始全文」或「未遮罩機敏明文」的欄位，
 * 確保稽核資料庫不會成為機敏資料的二次外洩破口。
 */
@Entity
@Table(
        name = "dlp_inspection_audit",
        indexes = {
                @Index(name = "idx_dlp_audit_inspected_at", columnList = "inspected_at"),
                @Index(name = "idx_dlp_audit_trace_id", columnList = "trace_id"),
                @Index(name = "idx_dlp_audit_action_time", columnList = "disposition_action, inspected_at")
        }
)
public class InspectionAuditEntity {

    private static final String ACTION_ALLOW = "ALLOW";
    private static final String ACTION_BLOCK = "BLOCK";

    /** 單次掃描檢查唯一識別碼（主鍵） */
    @Id
    @Column(name = "inspection_id", nullable = false, length = 64)
    private String inspectionId;

    /** 外部請求追蹤識別碼（供跨系統日誌關聯） */
    @Column(name = "trace_id", length = 128)
    private String traceId;

    /** 本次掃描所套用的防護策略識別碼 */
    @Column(name = "policy_id", nullable = false, length = 64)
    private String policyId;

    /** 資料輸入管道代碼（對應 {@code ContentChannel} 列舉名稱） */
    @Column(name = "channel", nullable = false, length = 32)
    private String channel;

    /** 依檔案特徵位元組辨識出之真實 MIME 類型（純文字掃描為 {@code text/plain}） */
    @Column(name = "detected_mime_type", nullable = false, length = 128)
    private String detectedMimeType;

    /** 最終決定的處置動作代碼（對應 {@code DispositionAction} 列舉名稱） */
    @Column(name = "disposition_action", nullable = false, length = 32)
    private String dispositionAction;

    /** 本次檢查所有命中項目中的最高信心分數（無命中時為 0.0） */
    @Column(name = "highest_score", nullable = false)
    private double highestScore;

    /** 本次檢查命中的機敏資料總筆數 */
    @Column(name = "finding_count", nullable = false)
    private int findingCount;

    /** 命中的機敏資料分類代碼摘要清單（以 JSON 陣列格式儲存） */
    @Convert(converter = StringListJsonConverter.class)
    @Column(name = "detected_types", nullable = false, length = 2000)
    private List<String> detectedTypes = new ArrayList<>();

    /** 掃描檢查完成時間（稽核時間軸主索引欄位） */
    @Column(name = "inspected_at", nullable = false, updatable = false)
    private Instant inspectedAt;

    /**
     * JPA 規範必要之無參數建構子。
     */
    protected InspectionAuditEntity() {
    }

    private InspectionAuditEntity(
            String inspectionId,
            String traceId,
            String policyId,
            String channel,
            String detectedMimeType,
            String dispositionAction,
            double highestScore,
            int findingCount,
            List<String> detectedTypes,
            Instant inspectedAt
    ) {
        this.inspectionId = inspectionId;
        this.traceId = traceId;
        this.policyId = policyId;
        this.channel = channel;
        this.detectedMimeType = detectedMimeType;
        this.dispositionAction = dispositionAction;
        this.highestScore = highestScore;
        this.findingCount = findingCount;
        this.detectedTypes = detectedTypes;
        this.inspectedAt = inspectedAt;
    }

    /**
     * 建立一筆不可變的掃描稽核主表紀錄並強制檢核所有不變條件。
     *
     * @param inspectionId      檢查唯一識別碼（不可空白）
     * @param traceId           外部追蹤識別碼（可為 null）
     * @param policyId          套用策略識別碼（不可空白）
     * @param channel           輸入管道代碼（不可空白）
     * @param detectedMimeType  真實檔案 MIME 類型（不可空白）
     * @param dispositionAction 最終處置動作代碼（不可空白）
     * @param highestScore      最高信心分數（0.0 ~ 1.0）
     * @param findingCount      命中總筆數（不可為負數）
     * @param detectedTypes     命中機敏資料分類代碼清單（自動去重）
     * @param inspectedAt       掃描完成時間（不可為 null）
     * @return 驗證通過的不可變稽核主表實體
     * @throws IllegalArgumentException 當欄位缺失或數值範圍違法時拋出
     */
    public static InspectionAuditEntity record(
            String inspectionId,
            String traceId,
            String policyId,
            String channel,
            String detectedMimeType,
            String dispositionAction,
            double highestScore,
            int findingCount,
            List<String> detectedTypes,
            Instant inspectedAt
    ) {
        requireNonBlank(inspectionId, "inspectionId");
        requireNonBlank(policyId, "policyId");
        requireNonBlank(channel, "channel");
        requireNonBlank(detectedMimeType, "detectedMimeType");
        requireNonBlank(dispositionAction, "dispositionAction");
        Objects.requireNonNull(inspectedAt, "inspectedAt must not be null");
        if (Double.isNaN(highestScore) || highestScore < 0.0 || highestScore > 1.0) {
            throw new IllegalArgumentException("highestScore must be between 0.0 and 1.0");
        }
        if (findingCount < 0) {
            throw new IllegalArgumentException("findingCount must not be negative");
        }
        List<String> sanitizedTypes = sanitizeDistinctList(detectedTypes);
        if (findingCount == 0 && !sanitizedTypes.isEmpty()) {
            throw new IllegalArgumentException("detectedTypes must be empty when findingCount is 0");
        }

        return new InspectionAuditEntity(
                inspectionId.trim(),
                traceId == null || traceId.isBlank() ? null : traceId.trim(),
                policyId.trim(),
                channel.trim(),
                detectedMimeType.trim(),
                dispositionAction.trim(),
                highestScore,
                findingCount,
                sanitizedTypes,
                inspectedAt
        );
    }

    /**
     * 判斷本次掃描是否觸發阻斷（BLOCK）處置。
     *
     * @return {@code true} 表示已被阻斷
     */
    public boolean isBlocked() {
        return ACTION_BLOCK.equals(this.dispositionAction);
    }

    /**
     * 判斷本次掃描是否屬於需資安團隊關注之非放行事件（AUDIT / MASK / DELEGATE_ENCRYPT / BLOCK）。
     *
     * @return {@code true} 表示非放行事件
     */
    public boolean requiresAuditAttention() {
        return !ACTION_ALLOW.equals(this.dispositionAction);
    }

    /**
     * 判斷本次掃描是否命中至少一筆機敏資料。
     *
     * @return {@code true} 表示有命中機敏資料
     */
    public boolean hasSensitiveFindings() {
        return this.findingCount > 0;
    }

    /**
     * 判斷本次掃描命中摘要中是否包含指定的機敏資料分類。
     *
     * @param sensitivityType 機敏資料分類代碼
     * @return {@code true} 表示有命中該分類
     */
    public boolean containsSensitivityType(String sensitivityType) {
        if (sensitivityType == null || sensitivityType.isBlank()) {
            return false;
        }
        return this.detectedTypes.contains(sensitivityType.trim());
    }

    /**
     * 取得單次掃描檢查唯一識別碼。
     *
     * @return 檢查唯一識別碼
     */
    public String getInspectionId() {
        return inspectionId;
    }

    /**
     * 取得外部請求追蹤識別碼。
     *
     * @return 外部追蹤識別碼
     */
    public String getTraceId() {
        return traceId;
    }

    /**
     * 取得套用的防護策略識別碼。
     *
     * @return 防護策略識別碼
     */
    public String getPolicyId() {
        return policyId;
    }

    /**
     * 取得資料輸入管道代碼。
     *
     * @return 輸入管道代碼
     */
    public String getChannel() {
        return channel;
    }

    /**
     * 取得偵測到的真實檔案 MIME 類型。
     *
     * @return 真實 MIME 類型
     */
    public String getDetectedMimeType() {
        return detectedMimeType;
    }

    /**
     * 取得最終處置動作代碼。
     *
     * @return 處置動作代碼
     */
    public String getDispositionAction() {
        return dispositionAction;
    }

    /**
     * 取得本次檢查最高信心分數。
     *
     * @return 最高信心分數
     */
    public double getHighestScore() {
        return highestScore;
    }

    /**
     * 取得命中機敏資料總筆數。
     *
     * @return 命中總筆數
     */
    public int getFindingCount() {
        return findingCount;
    }

    /**
     * 取得命中機敏資料分類代碼唯讀清單。
     *
     * @return 不可變之機敏資料分類代碼清單
     */
    public List<String> getDetectedTypes() {
        return Collections.unmodifiableList(detectedTypes);
    }

    /**
     * 取得掃描檢查完成時間。
     *
     * @return 掃描完成時間
     */
    public Instant getInspectedAt() {
        return inspectedAt;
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
