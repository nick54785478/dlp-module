package com.dlp.application.port.out;

import com.dlp.application.shared.command.SaveDictionaryKeywordCommand;
import com.dlp.application.shared.dto.DictionaryKeywordGottenResult;
import com.dlp.application.shared.dto.DictionaryKeywordSearchedResult;
import com.dlp.application.shared.query.ListDictionaryKeywordQuery;
import com.dlp.application.shared.vo.DictionaryKeywordId;
import java.util.List;
import java.util.Optional;

/**
 * 敏感詞典持久化存取出站埠（Outbound Port）。
 * <p>
 * 負責 {@code dlp_dictionary_keyword} 資料表之儲存、查詢、唯一性檢核與刪除，隔離 ORM 細節。
 */
public interface DictionaryKeywordRepositoryPort {

    /**
     * 新增或更新單筆敏感詞彙。
     *
     * @param command 欲儲存之敏感詞彙寫入命令
     */
    void save(SaveDictionaryKeywordCommand command);

    /**
     * 依識別碼查詢單筆敏感詞彙。
     *
     * @param keywordId 敏感詞彙識別碼
     * @return 對應之敏感詞彙 DTO
     */
    Optional<DictionaryKeywordGottenResult> findById(DictionaryKeywordId keywordId);

    /**
     * 檢查指定正規化小寫詞彙是否已存在（不分大小寫唯一性驗證）。
     *
     * @param normalizedKeyword 去空白並轉小寫後之關鍵字
     * @return {@code true} 表示詞彙已存在
     */
    boolean existsByNormalizedKeyword(String normalizedKeyword);

    /**
     * 依啟用狀態、分類與關鍵字複合檢索敏感詞典。
     *
     * @param query 檢索條件物件
     * @return 檢索結果 DTO
     */
    DictionaryKeywordSearchedResult search(ListDictionaryKeywordQuery query);

    /**
     * 查詢所有已啟用之敏感詞彙清單（供熱重載背景重建 Aho-Corasick 自動機使用）。
     *
     * @return 啟用中之敏感詞彙 DTO 清單
     */
    List<DictionaryKeywordGottenResult> findAllEnabled();

    /**
     * 依識別碼刪除指定敏感詞彙。
     *
     * @param keywordId 欲刪除之敏感詞彙識別碼
     */
    void deleteById(DictionaryKeywordId keywordId);
}
