/**
 * L2 本地端命名實體辨識（NER）偵測引擎套件（ONNX Runtime Java + DJL HuggingFace Tokenizers）。
 * <p>
 * 套件分層結構：
 * <ul>
 *   <li>本套件根目錄：公開推論引擎入口（{@link com.dlp.infrastructure.engine.detection.ner.OnnxNerDetectionEngine}）。</li>
 *   <li>{@code model/}：不可變模型組態、缺檔行為策略與 Token 字元區間資料載體。</li>
 *   <li>{@code support/}：純 Java BIO／BIOES 標籤解碼器、跨視窗去重與多格式標籤設定載入器。</li>
 * </ul>
 */
package com.dlp.infrastructure.engine.detection.ner;
