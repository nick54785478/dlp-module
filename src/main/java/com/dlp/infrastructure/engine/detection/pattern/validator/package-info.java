/**
 * L1 正則規則第二段開放式演算法驗證器核心套件（Pattern Validator Core）。
 * <p>
 * 明確劃分三層職責（純 Java 實作，零 Spring 註解耦合）：
 * <ul>
 *   <li>本層（{@code validator/}）：開放式策略契約 {@link com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorStrategy}、
 *       註冊表 {@link com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorRegistry} 與
 *       內建工廠 {@link com.dlp.infrastructure.engine.detection.pattern.validator.BuiltInPatternValidatorStrategies}。</li>
 *   <li>{@code validator/strategy/}：6 組參數化通用驗證器實作（{@code NONE}、{@code SHANNON_ENTROPY}、
 *       {@code WEIGHTED_MODULO}、{@code MOD97_IBAN}、{@code CIDR_MATCH}、{@code LUHN}）。</li>
 *   <li>{@code validator/support/}：底層數學演算法與動態參數型別解析輔助工具。</li>
 * </ul>
 */
package com.dlp.infrastructure.engine.detection.pattern.validator;
