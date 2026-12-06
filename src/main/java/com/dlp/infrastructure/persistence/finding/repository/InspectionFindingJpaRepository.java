package com.dlp.infrastructure.persistence.finding.repository;

import com.dlp.infrastructure.persistence.finding.entity.InspectionFindingEntity;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * DLP 單筆機敏命中去敏明細 Spring Data JPA 儲存庫。
 * <p>
 * 負責儲存與查詢單次掃描所產生的已遮罩命中明細紀錄，供誤報分析、詳情檢索與統計聚合使用。
 */
public interface InspectionFindingJpaRepository extends JpaRepository<InspectionFindingEntity, String> {

    /**
     * 依所屬掃描檢查識別碼查詢所有命中明細。
     *
     * @param inspectionId 掃描檢查識別碼
     * @return 該次掃描的已去敏命中明細清單
     */
    List<InspectionFindingEntity> findByInspectionId(String inspectionId);

    /**
     * 依所屬掃描檢查識別碼查詢所有命中明細，並依文本出現位置與信心分數排序。
     *
     * @param inspectionId 掃描檢查識別碼
     * @return 排序後之已去敏命中明細清單
     */
    List<InspectionFindingEntity> findByInspectionIdOrderByStartIndexAscConfidenceScoreDesc(String inspectionId);

    /**
     * 批次查詢多筆掃描檢查識別碼所對應的全部去敏命中明細（供統計聚合使用，避免 N+1 查詢）。
     *
     * @param inspectionIds 掃描檢查識別碼集合
     * @return 對應之所有去敏命中明細清單
     */
    List<InspectionFindingEntity> findByInspectionIdIn(Collection<String> inspectionIds);
}
