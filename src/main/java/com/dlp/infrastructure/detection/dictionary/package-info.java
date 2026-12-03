/**
 * 基礎設施層：L1 多關鍵字敏感詞典偵測引擎（Dictionary Detection）。
 * <p>
 * 預計封裝 Aho-Corasick 自動機演算法，支援大量敏感詞彙與企業專案代號單次掃描比對，
 * 由 {@code adapter} 適配至 {@code DictionaryDetectorPort}。
 */
package com.dlp.infrastructure.detection.dictionary;
