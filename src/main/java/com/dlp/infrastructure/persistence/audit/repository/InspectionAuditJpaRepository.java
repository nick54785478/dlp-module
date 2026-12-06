package com.dlp.infrastructure.persistence.audit.repository;

import com.dlp.infrastructure.persistence.audit.entity.InspectionAuditEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * DLP 掃描檢查與去敏稽核主表 Spring Data JPA 儲存庫。
 * <p>
 * 僅供基礎設施層 {@code com.dlp.infrastructure.adapter} 協調呼叫以實作 {@code AuditRecorderPort}
 * 及 {@code AuditRepositoryPort} 複合查詢與統計功能。
 */
public interface InspectionAuditJpaRepository
        extends JpaRepository<InspectionAuditEntity, String>, JpaSpecificationExecutor<InspectionAuditEntity> {

    /**
     * 依外部請求追蹤識別碼查詢關聯之掃描稽核紀錄。
     *
     * @param traceId 外部追蹤識別碼
     * @return 關聯之稽核主表清單
     */
    List<InspectionAuditEntity> findByTraceId(String traceId);

    /**
     * 依最終處置動作查詢稽核紀錄並依掃描時間由新至舊排序。
     *
     * @param dispositionAction 處置動作代碼（例如 BLOCK、AUDIT）
     * @return 符合條件之稽核主表清單
     */
    List<InspectionAuditEntity> findByDispositionActionOrderByInspectedAtDesc(String dispositionAction);
}
