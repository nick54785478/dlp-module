package com.dlp.infrastructure.engine.extraction.model;

import com.dlp.infrastructure.engine.extraction.TikaContentExtractionEngine;

/**
 * 檔案擷取安全上限不可變設定值（Pure Value Carrier）。
 * <p>
 * 由 {@code config} 層組裝並傳入 {@link TikaContentExtractionEngine}，使基礎設施引擎不直接耦合
 * Spring 配置註解且便於單元測試客製化邊界上限。
 *
 * @param maxFileSizeBytes            單檔最大允許位元組數
 * @param maxExtractedChars           最大抽取字元數
 * @param maxArchiveDepth             壓縮檔最大巢狀遞迴深度
 * @param maxArchiveEntries           壓縮檔最大總條目數
 * @param maxUncompressedArchiveBytes 壓縮檔累計最大解壓縮位元組數
 * @param maxCompressionRatio         壓縮檔最大允許膨脹倍數
 * @param minBytesForRatioCheck       啟動膨脹比率檢核之最小解壓縮位元組數
 */
public record ExtractionSecurityLimits(
        long maxFileSizeBytes,
        int maxExtractedChars,
        int maxArchiveDepth,
        int maxArchiveEntries,
        long maxUncompressedArchiveBytes,
        double maxCompressionRatio,
        long minBytesForRatioCheck
) {

    /**
     * 建立安全上限設定並驗證所有上限數值皆為正數。
     *
     * @throws IllegalArgumentException 當任一上限設定小於或等於 0 時拋出
     */
    public ExtractionSecurityLimits {
        if (maxFileSizeBytes <= 0 || maxExtractedChars <= 0 || maxArchiveDepth <= 0
                || maxArchiveEntries <= 0 || maxUncompressedArchiveBytes <= 0
                || maxCompressionRatio <= 0.0 || minBytesForRatioCheck < 0) {
            throw new IllegalArgumentException("All extraction security limits must be positive");
        }
    }
}
