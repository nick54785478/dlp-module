package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 敏感詞典清單查詢回應載體（Outbound Resource / Pure Data Carrier）。
 */
@Schema(description = "敏感詞典詞彙檢索清單回應載體")
public record DictionaryKeywordListedResource(
        List<DictionaryKeywordRetrievedResource> items,
        int totalCount
) {
}
