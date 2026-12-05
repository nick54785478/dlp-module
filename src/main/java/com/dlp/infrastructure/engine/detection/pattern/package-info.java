/**
 * 基礎設施層：L1 結構化正則與演算法校驗偵測引擎（Pattern Detection）。
 * <p>
 * 依職責清楚切分為三個層次（純 Java 實作，零遮罩引擎相依）：
 * <ul>
 *   <li>本層（{@code pattern/}）：核心線性掃描與熱重載引擎
 *       {@link com.dlp.infrastructure.engine.detection.pattern.Re2jPatternDetectionEngine}。</li>
 *   <li>{@code pattern/catalog/}：系統內建 12 條預設規則目錄
 *       {@link com.dlp.infrastructure.engine.detection.pattern.catalog.BuiltInPatternRuleCatalog}。</li>
 *   <li>{@code pattern/validator/}：開放式第二段驗證器契約、註冊表，以及 {@code strategy/} 參數化引擎與
 *       {@code support/} 底層演算法支援工具。</li>
 * </ul>
 */
package com.dlp.infrastructure.engine.detection.pattern;
