package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * 敏感詞彙更新完成回應載體（Outbound Resource / Pure Data Carrier）。
 */
@Schema(description = "敏感詞典詞彙更新完成回應載體")
public record DictionaryKeywordUpdatedResource(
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
