/**
 * 基礎設施層：L1 敏感詞典偵測引擎（Aho-Corasick Dictionary Detection）。
 * <p>
 * 封裝 Aho-Corasick 多模式字串自動機，支援單次線性掃描比對企業機密等級標記、
 * 內部專案代號與自訂敏感關鍵字詞典，由 {@code adapter} 適配至 {@code DictionaryDetectorPort}。
 */
package com.dlp.infrastructure.engine.detection.dictionary;
