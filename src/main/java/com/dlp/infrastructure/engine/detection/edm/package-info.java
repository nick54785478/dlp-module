/**
 * 基礎設施層：L1 企業精準名單比對引擎（Exact Data Match, EDM）。
 * <p>
 * 以 Google Guava {@code BloomFilter} 結合強制加鹽 {@code Salted SHA-256} 雜湊指紋與選配二次精準確認，
 * 實作零明文、低延遲且防變形繞過（NFKC／大小寫／分隔符正規化）之企業精準名單偵測能力，
 * 由 {@code adapter} 適配至 {@code ExactDataMatcherPort}。
 * <p>
 * 套件分層結構：
 * <ul>
 *   <li>本套件根目錄：公開精準名單引擎入口（{@link com.dlp.infrastructure.engine.detection.edm.BloomFilterEdmEngine}）。</li>
 *   <li>{@code model/}：不可變索引設定（{@code EdmIndexSpec}）、指紋快照（{@code EdmSnapshot}）與分詞候選區間資料載體（{@code TokenCandidate}）。</li>
 *   <li>{@code support/}：智慧分詞器（{@code EdmTokenizer}）與正規化／加鹽雜湊工具（{@code EdmTokenNormalizer}）。</li>
 * </ul>
 */
package com.dlp.infrastructure.engine.detection.edm;
