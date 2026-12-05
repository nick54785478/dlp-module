/**
 * 基礎設施層：本機核心技術引擎套件（Local Processing Engines）。
 * <p>
 * 集中收斂無外部網路相依的本機處理引擎，包含 {@code detection}（結構化規則與敏感詞典引擎）、
 * {@code extraction}（檔案內容擷取與安全防護引擎）、{@code masking}（無金鑰不可逆遮罩引擎）
 * 與 {@code shared}（各引擎共用不可變規格模型），由 {@code com.dlp.infrastructure.adapter} 協調呼叫。
 */
package com.dlp.infrastructure.engine;
