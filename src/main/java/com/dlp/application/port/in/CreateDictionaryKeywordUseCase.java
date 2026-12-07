package com.dlp.application.port.in;

import com.dlp.application.shared.command.CreateDictionaryKeywordCommand;
import com.dlp.application.shared.dto.DictionaryKeywordCreatedResult;
import com.dlp.application.shared.exception.DuplicateDictionaryKeywordException;

/**
 * 新增自訂敏感詞彙並立即熱重載 Aho-Corasick 自動機之入站埠（Inbound Port / UseCase）。
 */
public interface CreateDictionaryKeywordUseCase {

    /**
     * 建立新的自訂敏感詞彙，寫入資料庫後立即重建並原子切換線上詞典快照。
     *
     * @param command 新增敏感詞彙命令物件
     * @return 建立完成之敏感詞彙 DTO
     * @throws DuplicateDictionaryKeywordException 當同詞彙（不分大小寫）已存在時拋出
     * @throws IllegalArgumentException            當詞彙空白、分類空白或信心分數超出範圍時拋出
     */
    DictionaryKeywordCreatedResult execute(CreateDictionaryKeywordCommand command);
}
