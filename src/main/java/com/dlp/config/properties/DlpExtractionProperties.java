package com.dlp.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 檔案內容擷取與 ZIP Bomb 安全防護上限配置（Configuration Layer）。
 * <p>
 * 綁定 {@code dlp.extraction.*} 屬性，統一管理檔案最大體積、抽取字數上限、
 * 壓縮檔最大遞迴深度、最大條目數與解壓縮膨脹防護門檻。
 */
@ConfigurationProperties(prefix = "dlp.extraction")
public class DlpExtractionProperties {

    /**
     * 單檔允許的最大原始位元組體積（預設 10 MB）
     */
    private long maxFileSizeBytes = 10L * 1024 * 1024;

    /**
     * 單次檔案解析最多抽取的純文字字元數（預設 200,000 字元）
     */
    private int maxExtractedChars = 200_000;

    /**
     * 壓縮檔允許的最大巢狀遞迴層數（預設 3 層）
     */
    private int maxArchiveDepth = 3;

    /**
     * 壓縮檔允許的最大總檔案條目數（預設 100 筆）
     */
    private int maxArchiveEntries = 100;

    /**
     * 壓縮檔解壓縮後的累計最大位元組數（預設 50 MB）
     */
    private long maxUncompressedArchiveBytes = 50L * 1024 * 1024;

    /**
     * 壓縮檔最大允許膨脹比率（解壓縮總位元組數 / 原始壓縮檔位元組數，預設 100 倍）
     */
    private double maxCompressionRatio = 100.0;

    /**
     * 啟動膨脹比率檢核的最小解壓縮位元組門檻（避免極小合法文字檔誤觸比率警告，預設 1024 bytes）
     */
    private long minBytesForRatioCheck = 1024L;

    public long getMaxFileSizeBytes() {
        return maxFileSizeBytes;
    }

    public void setMaxFileSizeBytes(long maxFileSizeBytes) {
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    public int getMaxExtractedChars() {
        return maxExtractedChars;
    }

    public void setMaxExtractedChars(int maxExtractedChars) {
        this.maxExtractedChars = maxExtractedChars;
    }

    public int getMaxArchiveDepth() {
        return maxArchiveDepth;
    }

    public void setMaxArchiveDepth(int maxArchiveDepth) {
        this.maxArchiveDepth = maxArchiveDepth;
    }

    public int getMaxArchiveEntries() {
        return maxArchiveEntries;
    }

    public void setMaxArchiveEntries(int maxArchiveEntries) {
        this.maxArchiveEntries = maxArchiveEntries;
    }

    public long getMaxUncompressedArchiveBytes() {
        return maxUncompressedArchiveBytes;
    }

    public void setMaxUncompressedArchiveBytes(long maxUncompressedArchiveBytes) {
        this.maxUncompressedArchiveBytes = maxUncompressedArchiveBytes;
    }

    public double getMaxCompressionRatio() {
        return maxCompressionRatio;
    }

    public void setMaxCompressionRatio(double maxCompressionRatio) {
        this.maxCompressionRatio = maxCompressionRatio;
    }

    public long getMinBytesForRatioCheck() {
        return minBytesForRatioCheck;
    }

    public void setMinBytesForRatioCheck(long minBytesForRatioCheck) {
        this.minBytesForRatioCheck = minBytesForRatioCheck;
    }
}
