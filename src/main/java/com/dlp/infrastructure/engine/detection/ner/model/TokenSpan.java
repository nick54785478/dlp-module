package com.dlp.infrastructure.engine.detection.ner.model;

/**
 * 單一 Token 對應原始文本之字元區間與特殊標記資訊（Pure Data Carrier）。
 * <p>
 * 供 {@code OnnxNerDetectionEngine} 與 {@code BioTagDecoder} 在分詞與 BIO 解碼之間傳遞座標映射，
 * 標示諸如 {@code [CLS]}、{@code [SEP]}、{@code [PAD]} 等不參與實體合併之特殊 Token。
 *
 * @param startOffset  於原始文本中之起始字元索引（含）
 * @param endOffset    於原始文本中之結束字元索引（不含）
 * @param specialToken {@code true} 表示為模型特殊標記（不參與實體解碼並中斷前序實體）
 */
public record TokenSpan(int startOffset, int endOffset, boolean specialToken) {
}
