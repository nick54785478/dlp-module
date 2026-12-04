/**
 * 基礎設施層：L1 規則與演算法校驗偵測引擎（Pattern Detection）。
 * <p>
 * 封裝 Google RE2/J 線性正則引擎、台灣個資與統編檢核碼、信用卡 Luhn 演算法、
 * Shannon Entropy 資訊熵檢測與上下文視窗加權邏輯，由 {@code adapter} 適配至 {@code PatternDetectorPort}。
 */
package com.dlp.infrastructure.engine.detection.pattern;
