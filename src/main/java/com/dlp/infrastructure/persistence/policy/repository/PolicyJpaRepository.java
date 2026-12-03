package com.dlp.infrastructure.persistence.policy.repository;

import com.dlp.infrastructure.persistence.policy.entity.PolicyEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * DLP 防護策略主表 Spring Data JPA 儲存庫。
 * <p>
 * 僅供基礎設施層 {@code com.dlp.infrastructure.adapter} 協調呼叫以實作 {@code PolicyRepositoryPort}，
 * 嚴禁由應用層直接依賴。
 */
public interface PolicyJpaRepository extends JpaRepository<PolicyEntity, String> {

    /**
     * 查詢系統目前啟用中之預設防護策略。
     *
     * @return 預設啟用之防護策略實體
     */
    Optional<PolicyEntity> findFirstByDefaultPolicyTrueAndEnabledTrue();

    /**
     * 查詢所有已啟用的防護策略清單。
     *
     * @return 啟用中策略清單
     */
    List<PolicyEntity> findByEnabledTrue();

    /**
     * 檢查指定策略名稱是否已存在。
     *
     * @param name 策略名稱
     * @return {@code true} 表示名稱重複
     */
    boolean existsByName(String name);
}
