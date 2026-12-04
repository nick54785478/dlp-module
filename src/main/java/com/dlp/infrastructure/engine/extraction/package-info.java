/**
 * 基礎設施層：檔案內容擷取與真實格式辨識引擎（Content Extraction）。
 * <p>
 * 封裝 Apache Tika 4.2.0 Magic Bytes 真實 MIME 辨識、多格式文件純文字抽取，
 * 以及檔案大小、壓縮遞迴深度與 ZIP Bomb 膨脹比率安全防護機制。
 */
package com.dlp.infrastructure.engine.extraction;
