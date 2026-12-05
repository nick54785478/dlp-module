package com.dlp.infrastructure.persistence.patternrule.repository;

import com.dlp.infrastructure.persistence.patternrule.entity.PatternRuleEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 全域 L1 正則偵測規則 Spring Data JPA 儲存庫（對應資料表：{@code dlp_pattern_rule}）。
 */
public interface PatternRuleJpaRepository extends JpaRepository<PatternRuleEntity, String> {

    /**
     * 檢查指定業務規則代碼是否已存在。
     *
     * @param ruleCode 業務規則代碼
     * @return {@code true} 表示該規則代碼已存在
     */
    boolean existsByRuleCode(String ruleCode);

    /**
     * 查詢所有啟用中之正則規則，依規則代碼升冪排序（供啟動與熱重載快照用）。
     *
     * @return 所有啟用中之正則規則清單
     */
    List<PatternRuleEntity> findByEnabledTrueOrderByRuleCodeAsc();

    /**
     * 查詢全部正則規則並依內建優先、規則代碼升冪排序。
     *
     * @return 全量正則規則清單
     */
    List<PatternRuleEntity> findAllByOrderByBuiltInDescRuleCodeAsc();
}
