/**
 * 基礎設施層：本機引擎共用模型與規格套件（Engine Shared Models）。
 * <p>
 * 集中存放各本機技術引擎使用之不可變規格模型、純命中結果與安全上限設定載體（如 {@link DetectionMatch}、
 * {@link PatternRuleSpec}、{@link DictionaryKeywordSpec}、{@link EdmIndexConfig}
 * 與 {@link ExtractionSecurityLimits}），使引擎實作與資料模型職責分離。
 */
package com.dlp.infrastructure.engine.shared;
