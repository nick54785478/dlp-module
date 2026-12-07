package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 分頁檢索 EDM 指紋庫回應載體（Pure Data Carrier）。
 *
 * @param items      本頁 EDM 指紋明細清單
 * @param totalCount 符合條件之總筆數
 * @param page       目前頁碼（從 0 開始）
 * @param size       每頁筆數
 * @param totalPages 總頁數
 */
@Schema(description = "EDM 指紋庫分頁檢索回應")
public record EdmFingerprintListedResource(
        List<EdmFingerprintRetrievedResource> items,
        long totalCount,
        int page,
        int size,
        int totalPages
) {
}
