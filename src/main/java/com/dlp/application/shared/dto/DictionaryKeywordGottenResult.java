package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.DictionaryKeywordId;
import java.time.Instant;

/**
 * 敏感詞典單筆詞彙結果資料傳輸物件（DTO - Pure Data Carrier）。
 * <p>
 * 僅作為純資料載體，不含任何轉換方法；與投影視圖之間的轉換由 {@code DictionaryKeywordDtoAssembler} 執行。
 *
 * @param keywordId         詞彙唯一識別碼
 * @param keyword           原始顯示詞彙（例如 {@code 極機密}、{@code Project-Orion}）
 * @param normalizedKeyword 去空白並轉小寫後之唯一正規化鍵
 * @param category          詞彙業務分類（如 {@code CLASSIFICATION}、{@code PROJECT_CODE}、{@code BLACKLIST}）
 * @param confidenceScore   命中該詞彙時之信心分數（0.0 ~ 1.0）
 * @param description       詞彙用途與維護說明
 * @param builtIn           是否為系統啟動預載之內建詞彙（內建詞禁止硬刪除，可停用或調分）
 * @param enabled           全域啟停開關
 * @param updatedAt         最後異動時間（UTC）
 */
public record DictionaryKeywordGottenResult(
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
