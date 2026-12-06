/**
 * 基礎設施層：偵測引擎共用純命中結果模型（Detection Engine Models）。
 * <p>
 * 存放所有偵測引擎（{@code pattern}、{@code dictionary}、{@code edm}、{@code ner}）統一回傳之
 * 不可變純命中模型 {@link com.dlp.infrastructure.engine.detection.model.DetectionMatch}，
 * 徹底解耦偵測演算法與遮罩引擎。
 */
package com.dlp.infrastructure.engine.detection.model;
