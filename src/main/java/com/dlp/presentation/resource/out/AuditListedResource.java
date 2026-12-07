package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 分頁去敏稽核紀錄檢索回應載體（Outbound Resource / Pure Data Carrier）。
 */
@Schema(description = "分頁去敏掃描稽核紀錄檢索清單回應載體")
public record AuditListedResource(
        List<AuditRetrievedResource> items,
        long totalCount,
        int page,
        int size,
        int totalPages
) {
}
