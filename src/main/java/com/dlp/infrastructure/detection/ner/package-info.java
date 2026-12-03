/**
 * 基礎設施層：L2 本地端 NER 推論引擎（NER Detection）。
 * <p>
 * 預計封裝 ONNX Runtime Java 與 DJL HuggingFace Tokenizers，於 JVM 內執行輕量本地模型
 * （如 GLiNER-ONNX），由 {@code adapter} 適配至 {@code NerDetectorPort}。
 */
package com.dlp.infrastructure.detection.ner;
