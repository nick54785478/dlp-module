package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.DictionaryKeywordId;
import java.time.Instant;

/**
 * 持久化寫入敏感詞典詞彙命令物件（Outbound Write Command）。
 * <p>
 * 傳遞至 {@code DictionaryKeywordRepositoryPort} 執行敏感詞彙的新增或更新落盤，
 * 與查詢端 {@code DictionaryKeywordGottenResult} 徹底隔離。
 *
 * @param keywordId         詞彙唯一識別碼
 * @param keyword           原始顯示詞彙
 * @param normalizedKeyword 去空白並轉小寫後之唯一正規化鍵
 * @param category          詞彙業務分類（大寫）
 * @param confidenceScore   命中該詞彙時之信心分數（0.0 ~ 1.0）
 * @param description       詞彙用途與維護說明
 * @param builtIn           是否為系統預載內建詞彙
 * @param enabled           全域啟停開關
 * @param updatedAt         最後異動時間（UTC）
 */
public record SaveDictionaryKeywordCommand(
        DictionaryKeywordId keywordId,
        String keyword,
        String normalizedKeyword,
        String category,
        double confidenceScore,
        String description,
        boolean builtIn,
        boolean enabled,
        Instant updatedAt
) {
}
