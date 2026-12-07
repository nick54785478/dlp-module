package com.dlp.application.port.out;

import com.dlp.application.shared.dto.ExtractedContentGottenResult;

/**
 * 檔案內容擷取與真實格式辨識出站埠（Outbound Port）。
 * <p>
 * 定義應用層向基礎設施層請求檔案解析的合約（預計由 Apache Tika 適配器實作），
 * 負責依檔案特徵位元組（Magic Bytes）判斷真實 MIME 類型，並自 PDF、Office、Email
 * 與壓縮檔中抽取可掃描純文字。方法簽章嚴禁暴露任何解析框架之技術物件。
 */
public interface ContentExtractorPort {

    /**
     * 解析原始檔案位元組並抽取其真實 MIME 類型與可掃描純文字內容。
     *
     * @param rawContent 檔案原始位元組陣列
     * @param fileName   原始檔案名稱（僅供格式輔助提示）
     * @return 包含真實 MIME 類型、抽取文字與檔案中繼資料的擷取結果 DTO
     */
    ExtractedContentGottenResult extract(byte[] rawContent, String fileName);
}
