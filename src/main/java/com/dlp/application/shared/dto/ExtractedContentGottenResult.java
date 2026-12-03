package com.dlp.application.shared.dto;

import java.util.Map;

/**
 * 文件內容擷取結果 DTO（Pure Data Carrier）。
 * <p>
 * 承載內容擷取埠（例如 Apache Tika 適配器）依 Magic Bytes 辨識出的真實檔案類型、
 * 抽取出的純文字內容與檔案中繼資料，完全與底層解析技術解耦。
 *
 * @param detectedMimeType 依檔案特徵位元組辨識出之真實 MIME 類型
 * @param extractedText    自文件或壓縮檔抽取出的可掃描純文字內容
 * @param metadata         抽取過程取得之檔案中繼資料鍵值對
 */
public record ExtractedContentGottenResult(
        String detectedMimeType,
        String extractedText,
        Map<String, String> metadata
) {
}
