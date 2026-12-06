/**
 * L2 本地端 Ollama 語意風險複檢模組（External - Semantic）。
 * <p>
 * 本層保留核心入口 {@link com.dlp.infrastructure.external.semantic.OllamaSemanticReviewClient}，
 * 其餘元件依單一職責下沉至專屬子套件：
 * <ul>
 *   <li>{@code model/}：不可變組態規格與結構化風險判定模型（Pure Data Carriers）。</li>
 *   <li>{@code support/}：防 Prompt Injection 邊界組裝器與 Ollama JSON 編解碼工具。</li>
 *   <li>{@code exception/}：語意複檢連線、逾時與解析例外。</li>
 * </ul>
 */
package com.dlp.infrastructure.external.semantic;
