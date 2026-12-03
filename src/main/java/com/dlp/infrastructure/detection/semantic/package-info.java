/**
 * 基礎設施層：L2 本地端語意複檢引擎（Semantic Review）。
 * <p>
 * 預計封裝 Spring AI 與本地 Ollama 用戶端，於高風險模糊語境下呼叫本地小型語言模型進行複檢，
 * 由 {@code adapter} 適配至 {@code SemanticReviewerPort}。
 */
package com.dlp.infrastructure.detection.semantic;
