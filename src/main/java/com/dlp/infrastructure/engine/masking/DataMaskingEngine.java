package com.dlp.infrastructure.engine.masking;

import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.TextSpan;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 無金鑰不可逆資料遮罩技術引擎（Infrastructure Layer）。
 * <p>
 * 負責合併重疊或相鄰之 {@link TextSpan} 區間，並依 {@link MaskingMode} 執行部分遮罩、
 * 全遮蔽或 SHA-256 單向雜湊替換。本引擎不涉及任何加解密金鑰，專司 DLP 職責內之不可逆保護。
 */
@Component
public class DataMaskingEngine {

    private static final String REDACTED_TOKEN = "[REDACTED]";
    private static final int HASH_PREFIX_LENGTH = 12;

    /**
     * 依據給定命中區間清單與遮罩模式，對原文執行不可逆去敏替換。
     *
     * @param originalContent 原始文本內容
     * @param spans           需要遮罩的字元區間清單（可未排序或彼此重疊）
     * @param maskingMode     不可逆遮罩模式
     * @return 完成遮罩後的文字內容
     */
    public String applyMask(String originalContent, List<TextSpan> spans, MaskingMode maskingMode) {
        Objects.requireNonNull(maskingMode, "maskingMode must not be null");
        if (originalContent == null || originalContent.isEmpty() || spans == null || spans.isEmpty()) {
            return originalContent;
        }

        List<TextSpan> merged = mergeSpans(spans, originalContent.length());
        if (merged.isEmpty()) {
            return originalContent;
        }

        StringBuilder result = new StringBuilder(originalContent.length());
        int cursor = 0;
        for (TextSpan span : merged) {
            if (span.startIndex() > cursor) {
                result.append(originalContent, cursor, span.startIndex());
            }
            String secretSegment = originalContent.substring(span.startIndex(), span.endIndex());
            result.append(maskSegment(secretSegment, maskingMode));
            cursor = span.endIndex();
        }
        if (cursor < originalContent.length()) {
            result.append(originalContent, cursor, originalContent.length());
        }
        return result.toString();
    }

    /**
     * 針對單一機敏片段執行指定模式的不可逆遮罩。
     *
     * @param rawSegment  單筆命中之原始機敏片段
     * @param maskingMode 不可逆遮罩模式
     * @return 遮罩後的去敏字串
     */
    public String maskSegment(String rawSegment, MaskingMode maskingMode) {
        Objects.requireNonNull(maskingMode, "maskingMode must not be null");
        if (rawSegment == null || rawSegment.isEmpty()) {
            return REDACTED_TOKEN;
        }
        return switch (maskingMode) {
            case PARTIAL_MASK -> partialMask(rawSegment);
            case FULL_REDACT -> REDACTED_TOKEN;
            case ONE_WAY_HASH -> oneWayHash(rawSegment);
        };
    }

    /**
     * 合併重疊或相鄰之字元區間，並裁剪至有效文本長度範圍內。
     *
     * @param spans      原始命中區間清單
     * @param textLength 原始文本總長度
     * @return 排序後且互不重疊之合併區間清單
     */
    public List<TextSpan> mergeSpans(List<TextSpan> spans, int textLength) {
        if (spans == null || spans.isEmpty() || textLength <= 0) {
            return List.of();
        }
        List<TextSpan> valid = new ArrayList<>();
        for (TextSpan span : spans) {
            if (span == null) {
                continue;
            }
            int start = Math.max(0, Math.min(span.startIndex(), textLength));
            int end = Math.max(start, Math.min(span.endIndex(), textLength));
            if (end > start) {
                valid.add(new TextSpan(start, end));
            }
        }
        if (valid.isEmpty()) {
            return List.of();
        }
        valid.sort(Comparator.comparingInt(TextSpan::startIndex)
                .thenComparing(Comparator.comparingInt(TextSpan::endIndex).reversed()));

        List<TextSpan> merged = new ArrayList<>();
        TextSpan current = valid.getFirst();
        for (int i = 1; i < valid.size(); i++) {
            TextSpan next = valid.get(i);
            if (next.startIndex() <= current.endIndex()) {
                current = new TextSpan(current.startIndex(), Math.max(current.endIndex(), next.endIndex()));
            } else {
                merged.add(current);
                current = next;
            }
        }
        merged.add(current);
        return merged;
    }

    private static String partialMask(String segment) {
        int length = segment.length();
        if (length <= 4) {
            return "*".repeat(length);
        }
        int visiblePrefix;
        int visibleSuffix;
        if (length >= 8) {
            visiblePrefix = 3;
            visibleSuffix = 3;
        } else {
            visiblePrefix = 1;
            visibleSuffix = 1;
        }
        int maskedCount = length - visiblePrefix - visibleSuffix;
        return segment.substring(0, visiblePrefix)
                + "*".repeat(maskedCount)
                + segment.substring(length - visibleSuffix);
    }

    private static String oneWayHash(String segment) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(segment.getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().formatHex(hashed);
            return "[HASH:" + hex.substring(0, HASH_PREFIX_LENGTH) + "]";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable in JVM", e);
        }
    }
}
