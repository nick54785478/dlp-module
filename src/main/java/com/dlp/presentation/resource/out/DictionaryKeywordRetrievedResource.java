package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * 單筆敏感詞彙查詢回應載體（Outbound Resource / Pure Data Carrier）。
 */
@Schema(description = "單筆敏感詞典詞彙明細回應載體")
public record DictionaryKeywordRetrievedResource(
        String keywordId,
        String keyword,
        String category,
        double confidenceScore,
        String description,
        boolean builtIn,
        boolean enabled,
        Instant updatedAt
) {
}
