/**
 * 基礎設施層：檔案格式辨識與內容擷取技術模組（Extraction）。
 * <p>
 * 預計封裝 Apache Tika 解析引擎與安全限制（檔案大小上限、壓縮檔遞迴深度與 ZIP Bomb 防護），
 * 由 {@code com.dlp.infrastructure.adapter} 適配至 {@code ContentExtractorPort}。
 */
package com.dlp.infrastructure.extraction;
