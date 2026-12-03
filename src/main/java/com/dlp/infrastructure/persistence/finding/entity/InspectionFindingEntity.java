package com.dlp.infrastructure.persistence.finding.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/**
 * DLP 單筆機敏命中去敏明細實體 — 不可變充血模型（對應資料表：{@code dlp_inspection_finding}）。
 * <p>
 * 屬於 Append-only 去敏明細實體，透過 {@code inspectionId} 邏輯對應 {@code dlp_inspection_audit}
 * （不建立 ORM 物件關聯綁定）。建立時強制驗證區間合法性、分數範圍與去敏片段非空約束，
 * 建立後不可修改歷史證據明細。
 * <p>
 * <strong>隱私安全硬性原則</strong>：{@code maskedSnippet} 必須在寫入前完成不可逆遮罩，
 * 嚴禁存入任何原始未去敏機敏明文。
 */
@Entity
@Table(
    name = "dlp_inspection_finding",
    indexes = {
        @Index(name = "idx_dlp_finding_inspection_id", columnList = "inspection_id"),
        @Index(name = "idx_dlp_finding_type_detector", columnList = "sensitivity_type, detector_name")
    }
)
public class InspectionFindingEntity {

    /**
     * 單筆命中明細唯一識別碼（主鍵）
     */
    @Id
    @Column(name = "finding_id", nullable = false, length = 64)
    private String findingId;

    /**
     * 所屬掃描檢查識別碼（關聯 {@code dlp_inspection_audit.inspection_id}）
     */
    @Column(name = "inspection_id", nullable = false, length = 64)
    private String inspectionId;

    /**
     * 命中的機敏資料分類代碼（對應 {@code SensitivityType} 列舉名稱）
     */
    @Column(name = "sensitivity_type", nullable = false, length = 64)
    private String sensitivityType;

    /**
     * 命中區間於文本中的起始索引（含）
     */
    @Column(name = "start_index", nullable = false)
    private int startIndex;

    /**
     * 命中區間於文本中的結束索引（不含）
     */
    @Column(name = "end_index", nullable = false)
    private int endIndex;

    /**
     * 本筆命中的綜合信心分數（0.0 ~ 1.0）
     */
    @Column(name = "confidence_score", nullable = false)
    private double confidenceScore;

    /**
     * 產出此命中的偵測器識別名稱（例如 {@code pattern-re2j}、{@code dict-ahocorasick}、{@code ner-gliner}）
     */
    @Column(name = "detector_name", nullable = false, length = 64)
    private String detectorName;

    /**
     * 經過不可逆遮罩後的簡短證據片段（嚴禁存儲完整原始明文）
     */
    @Column(name = "masked_snippet", nullable = false, length = 500)
    private String maskedSnippet;

    /**
     * 明細紀錄建立時間
     */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * JPA 規範必要之無參數建構子。
     */
    protected InspectionFindingEntity() {
    }

    private InspectionFindingEntity(
        String findingId,
        String inspectionId,
        String sensitivityType,
        int startIndex,
        int endIndex,
        double confidenceScore,
        String detectorName,
        String maskedSnippet,
        Instant createdAt
    ) {
        this.findingId = findingId;
        this.inspectionId = inspectionId;
        this.sensitivityType = sensitivityType;
        this.startIndex = startIndex;
        this.endIndex = endIndex;
        this.confidenceScore = confidenceScore;
        this.detectorName = detectorName;
        this.maskedSnippet = maskedSnippet;
        this.createdAt = createdAt;
    }

    /**
     * 建立一筆不可變的去敏命中明細紀錄並強制驗證所有不變條件。
     *
     * @param findingId       命中明細唯一識別碼（不可空白）
     * @param inspectionId    所屬檢查識別碼（不可空白）
     * @param sensitivityType 機敏資料分類代碼（不可空白）
     * @param startIndex      起始字元索引（含，必須大於等於 0）
     * @param endIndex        結束字元索引（不含，必須大於等於起始索引）
     * @param confidenceScore 綜合信心分數（0.0 ~ 1.0）
     * @param detectorName    偵測器識別名稱（不可空白）
     * @param maskedSnippet   已去敏遮罩之證據片段（不可空白）
     * @param createdAt       建立時間（不可為 null）
     * @return 驗證通過的不可變命中明細實體
     * @throws IllegalArgumentException 當任何欄位、索引區間或分數範圍不合法時拋出
     */
    public static InspectionFindingEntity record(
        String findingId,
        String inspectionId,
        String sensitivityType,
        int startIndex,
        int endIndex,
        double confidenceScore,
        String detectorName,
        String maskedSnippet,
        Instant createdAt
    ) {
        requireNonBlank(findingId, "findingId");
        requireNonBlank(inspectionId, "inspectionId");
        requireNonBlank(sensitivityType, "sensitivityType");
        requireNonBlank(detectorName, "detectorName");
        requireNonBlank(maskedSnippet, "maskedSnippet");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        if (startIndex < 0 || endIndex < startIndex) {
            throw new IllegalArgumentException(
                "Invalid finding span range: [" + startIndex + ", " + endIndex + ")");
        }
        if (Double.isNaN(confidenceScore) || confidenceScore < 0.0 || confidenceScore > 1.0) {
            throw new IllegalArgumentException("confidenceScore must be between 0.0 and 1.0");
        }

        return new InspectionFindingEntity(
            findingId.trim(),
            inspectionId.trim(),
            sensitivityType.trim(),
            startIndex,
            endIndex,
            confidenceScore,
            detectorName.trim(),
            maskedSnippet,
            createdAt
        );
    }

    /**
     * 計算本筆命中區間的字元長度。
     *
     * @return 命中片段字元長度
     */
    public int spanLength() {
        return this.endIndex - this.startIndex;
    }

    /**
     * 判斷本筆命中的信心分數是否達到指定門檻。
     *
     * @param threshold 目標信心分數門檻（0.0 ~ 1.0）
     * @return {@code true} 表示達到或超過該門檻
     * @throws IllegalArgumentException 當門檻超出 [0.0, 1.0] 範圍時拋出
     */
    public boolean meetsThreshold(double threshold) {
        if (Double.isNaN(threshold) || threshold < 0.0 || threshold > 1.0) {
            throw new IllegalArgumentException("threshold must be between 0.0 and 1.0");
        }
        return this.confidenceScore >= threshold;
    }

    /**
     * 取得命中明細唯一識別碼。
     *
     * @return 命中明細唯一識別碼
     */
    public String getFindingId() {
        return findingId;
    }

    /**
     * 取得所屬掃描檢查識別碼。
     *
     * @return 掃描檢查識別碼
     */
    public String getInspectionId() {
        return inspectionId;
    }

    /**
     * 取得命中的機敏資料分類代碼。
     *
     * @return 機敏資料分類代碼
     */
    public String getSensitivityType() {
        return sensitivityType;
    }

    /**
     * 取得命中區間起始索引（含）。
     *
     * @return 起始字元索引
     */
    public int getStartIndex() {
        return startIndex;
    }

    /**
     * 取得命中區間結束索引（不含）。
     *
     * @return 結束字元索引
     */
    public int getEndIndex() {
        return endIndex;
    }

    /**
     * 取得綜合信心分數。
     *
     * @return 信心分數
     */
    public double getConfidenceScore() {
        return confidenceScore;
    }

    /**
     * 取得產出此命中的偵測器識別名稱。
     *
     * @return 偵測器識別名稱
     */
    public String getDetectorName() {
        return detectorName;
    }

    /**
     * 取得已去敏遮罩的證據片段。
     *
     * @return 已遮罩證據片段
     */
    public String getMaskedSnippet() {
        return maskedSnippet;
    }

    /**
     * 取得明細紀錄建立時間。
     *
     * @return 建立時間
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    private static void requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
    }
}
