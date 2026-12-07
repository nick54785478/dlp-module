package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.DictionaryKeywordId;
import java.time.Instant;

/**
 * 敏感詞典詞彙更新完成結果 DTO（Write Result / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Ved + Result} 寫入端結果命名規範，專責回傳 {@code UpdateDictionaryKeywordUseCase}
 * 更新完成後之詞彙摘要，與查詢端 {@link DictionaryKeywordGottenResult} 分離。
 *
 * @param keywordId         詞彙唯一識別碼
 * @param keyword           原始顯示詞彙
 * @param normalizedKeyword 去空白並轉小寫後之唯一正規化鍵
 * @param category          詞彙業務分類
 * @param confidenceScore   命中該詞彙時之信心分數（0.0 ~ 1.0）
 * @param description       詞彙用途與維護說明
 * @param builtIn           是否為系統預載內建詞彙
 * @param enabled           全域啟停開關
 * @param updatedAt         最後異動時間（UTC）
 */
public record DictionaryKeywordUpdatedResult(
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
