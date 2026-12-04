package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.ContentExtractorPort;
import com.dlp.application.shared.dto.ExtractedContentGottenResult;
import com.dlp.infrastructure.engine.extraction.TikaContentExtractionEngine;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 檔案內容擷取與真實格式辨識出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link ContentExtractorPort}，委派 {@link TikaContentExtractionEngine} 執行
 * Apache Tika Magic Bytes 真實 MIME 辨識、純文字抽取與 ZIP Bomb 安全防護。
 */
@Component
public class ContentExtractorAdapter implements ContentExtractorPort {

    private final TikaContentExtractionEngine extractionEngine;

    /**
     * 建立檔案內容擷取出站適配器。
     *
     * @param extractionEngine 底層 Apache Tika 內容擷取與安全防護引擎
     */
    public ContentExtractorAdapter(TikaContentExtractionEngine extractionEngine) {
        this.extractionEngine = Objects.requireNonNull(extractionEngine, "extractionEngine must not be null");
    }

    /**
     * 擷取檔案之真實 MIME 類型、純文字內容與中繼資料。
     *
     * @param rawContent 檔案原始位元組陣列
     * @param fileName   原始檔案名稱（僅供格式輔助提示）
     * @return 內容擷取結果 DTO
     */
    @Override
    public ExtractedContentGottenResult extract(byte[] rawContent, String fileName) {
        return extractionEngine.extract(rawContent, fileName);
    }
}
