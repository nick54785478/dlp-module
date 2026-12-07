package com.dlp.infrastructure.persistence.edm.repository;

import com.dlp.infrastructure.persistence.edm.entity.EdmFingerprintEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * L1 企業精準名單（EDM）指紋庫 Spring Data JPA 儲存庫（Infrastructure Layer）。
 * <p>
 * 僅供基礎設施層適配器（{@code EdmFingerprintRepositoryAdapter}）與啟動初始化器使用，
 * 嚴禁由 Application 層直接注入。
 */
public interface EdmFingerprintJpaRepository extends JpaRepository<EdmFingerprintEntity, String> {

    /**
     * 檢查指定 64 碼小寫 Salted SHA-256 指紋是否已存在於資料庫。
     *
     * @param fingerprintHash 64 碼小寫指紋
     * @return {@code true} 表示指紋已存在
     */
    boolean existsByFingerprintHash(String fingerprintHash);

    /**
     * 依 64 碼小寫指紋查詢單筆指紋實體。
     *
     * @param fingerprintHash 64 碼小寫指紋
     * @return 指紋實體（若存在）
     */
    Optional<EdmFingerprintEntity> findByFingerprintHash(String fingerprintHash);

    /**
     * 查詢所有啟用中之 EDM 指紋清單（供熱重載 {@code BloomFilterEdmEngine} 快照使用）。
     *
     * @return 啟用中之指紋實體清單
     */
    List<EdmFingerprintEntity> findByEnabledTrueOrderByDatasetNameAscFingerprintIdAsc();

    /**
     * 查詢全部 EDM 指紋清單並依預載優先、資料集與識別碼升冪排序（供複合條件檢索與分頁使用）。
     *
     * @return 排序後之全部指紋實體清單
     */
    List<EdmFingerprintEntity> findAllByOrderByBuiltInDescDatasetNameAscFingerprintIdAsc();
}
