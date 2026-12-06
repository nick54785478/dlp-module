/**
 * 基礎設施層：本機核心技術引擎套件（Local Processing Engines）。
 * <p>
 * 集中收斂無外部網路相依的本機處理引擎，包含 {@code detection}（正則、詞典、EDM 與 ONNX NER 偵測引擎）、
 * {@code extraction}（檔案內容擷取與安全防護引擎）與 {@code masking}（無金鑰不可逆遮罩引擎），
 * 各引擎所屬之不可變規格與結果模型皆內聚於對應子套件的 {@code model/} 目錄下，
 * 由 {@code com.dlp.infrastructure.adapter} 協調呼叫。
 */
package com.dlp.infrastructure.engine;
