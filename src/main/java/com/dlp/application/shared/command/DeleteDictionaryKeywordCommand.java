package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.DictionaryKeywordId;

/**
 * 刪除自訂敏感詞彙命令物件（CQRS Command - Pure Data Carrier）。
 *
 * @param keywordId 欲刪除之敏感詞彙識別碼（系統內建詞彙禁止硬刪除）
 */
public record DeleteDictionaryKeywordCommand(
        DictionaryKeywordId keywordId
) {
}
