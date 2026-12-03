/**
 * 基礎設施層：L1 企業精準名單比對引擎（Exact Data Match, EDM）。
 * <p>
 * 預計封裝 Google Guava {@code BloomFilter} 與加鹽單向雜湊機制，
 * 在不存放客戶或員工明文的前提下完成快速比對，由 {@code adapter} 適配至 {@code ExactDataMatcherPort}。
 */
package com.dlp.infrastructure.detection.edm;
