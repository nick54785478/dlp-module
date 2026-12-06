package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.DictionaryKeywordId;

/**
 * 更新敏感詞彙設定命令物件（CQRS Command - Pure Data Carrier）。
 *
 * @param keywordId       目標敏感詞彙識別碼
 * @param category        更新後之詞彙業務分類
 * @param confidenceScore 更新後之命中信心分數（0.0 ~ 1.0）
 * @param description     更新後之詞彙說明（選填）
 * @param enabled         更新後之啟停狀態（改為 {@code false} 將立即自線上自動機移除）
 */
public record UpdateDictionaryKeywordCommand(
        DictionaryKeywordId keywordId,
        String category,
        double confidenceScore,
        String description,
        boolean enabled
) {
}
