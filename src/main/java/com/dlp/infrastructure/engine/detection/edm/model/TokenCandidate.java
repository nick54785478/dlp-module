package com.dlp.infrastructure.engine.detection.edm.model;

import com.dlp.application.shared.vo.TextSpan;

/**
 * 單一候選分詞及其在原始文本中之精準字元區間（Pure Data Carrier）。
 * <p>
 * 供 {@code EdmTokenizer} 與 {@code BloomFilterEdmEngine} 在分詞與雜湊比對階段之間傳遞原文片段
 * 及其半開區間 {@code [startIndex, endIndex)}，確保後續遮罩替換無位置偏差。
 *
 * @param rawText 原文片段
 * @param span    半開字元區間 {@code [startIndex, endIndex)}
 */
public record TokenCandidate(String rawText, TextSpan span) {
}
