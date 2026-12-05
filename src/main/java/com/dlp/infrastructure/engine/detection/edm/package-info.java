/**
 * 基礎設施層：L1 企業精準名單比對引擎（Exact Data Match, EDM）。
 * <p>
 * 以 Google Guava {@code BloomFilter} 結合強制加鹽 {@code Salted SHA-256} 雜湊指紋與選配二次精準確認，
 * 實作零明文、低延遲且防變形繞過（NFKC／大小寫／分隔符正規化）之企業精準名單偵測能力，
 * 由 {@code adapter} 適配至 {@code ExactDataMatcherPort}。
 */
package com.dlp.infrastructure.engine.detection.edm;
