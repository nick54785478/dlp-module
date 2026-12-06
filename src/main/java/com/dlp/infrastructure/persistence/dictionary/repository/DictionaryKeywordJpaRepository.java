package com.dlp.infrastructure.persistence.dictionary.repository;

import com.dlp.infrastructure.persistence.dictionary.entity.DictionaryKeywordEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * L1 敏感詞典 Spring Data JPA 儲存庫。
 * <p>
 * 提供 {@code dlp_dictionary_keyword} 之唯一性檢查、熱重載啟用詞彙讀取與清單排序查詢。
 */
public interface DictionaryKeywordJpaRepository extends JpaRepository<DictionaryKeywordEntity, String> {

    /**
     * 檢查正規化小寫敏感詞是否已存在（不分大小寫唯一性驗證）。
     *
     * @param normalizedKeyword 去空白並轉小寫後之關鍵字
     * @return {@code true} 表示該詞彙已存在
     */
    boolean existsByNormalizedKeyword(String normalizedKeyword);

    /**
     * 查詢所有啟用中之敏感詞彙（依正規化詞彙升冪排序，供熱重載重建自動機用）。
     *
     * @return 啟用中之敏感詞彙實體清單
     */
    List<DictionaryKeywordEntity> findByEnabledTrueOrderByNormalizedKeywordAsc();

    /**
     * 查詢全部敏感詞彙（內建詞優先，其次依正規化詞彙升冪排序）。
     *
     * @return 排序後之全部敏感詞彙實體清單
     */
    List<DictionaryKeywordEntity> findAllByOrderByBuiltInDescNormalizedKeywordAsc();
}
