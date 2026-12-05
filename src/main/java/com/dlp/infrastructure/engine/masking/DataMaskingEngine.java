package com.dlp.infrastructure.engine.masking;

import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.SensitivityType;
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

    /**
     * 全遮蔽模式（{@link MaskingMode#FULL_REDACT}）與空片段防禦回退時使用之固定替換標記
     */
    private static final String REDACTED_TOKEN = "[REDACTED]";

    /**
     * 單向雜湊模式（{@link MaskingMode#ONE_WAY_HASH}）輸出之 SHA-256 十六進位截斷字元長度（前 12 碼）
     */
    private static final int HASH_PREFIX_LENGTH = 12;

    /**
     * 依據給定命中區間清單與遮罩模式，對原文執行不可逆去敏替換。
     * <p>
     * <strong>執行步驟</strong>：
     * <ol>
     *   <li><strong>輸入防禦檢查</strong>：確認遮罩模式非空；若原文或區間清單為空則直接原樣返回。</li>
     *   <li><strong>區間正規化與合併</strong>：呼叫 {@link #mergeSpans(List, int)} 裁剪邊界、排序並合併所有重疊／相鄰區間，
     *       確保後續單趟拼接不會因替換字串長度改變而產生索引錯位。</li>
     *   <li><strong>單趟游標拼接</strong>：以 {@code cursor} 由左至右依序保留非機敏原文區段，
     *       並將每個機敏區間透過 {@link #maskSegment(String, MaskingMode)} 替換為去敏字串，最後補上尾段剩餘原文。</li>
     * </ol>
     *
     * @param originalContent 原始文本內容
     * @param spans           需要遮罩的字元區間清單（可未排序或彼此重疊）
     * @param maskingMode     不可逆遮罩模式
     * @return 完成遮罩後的文字內容
     */
    public String applyMask(String originalContent, List<TextSpan> spans, MaskingMode maskingMode) {
        // 步驟 1：驗證必填遮罩模式；若文本或命中區間為空則短路返回原文
        Objects.requireNonNull(maskingMode, "maskingMode must not be null");
        if (originalContent == null || originalContent.isEmpty() || spans == null || spans.isEmpty()) {
            return originalContent;
        }

        // 步驟 2：先合併重疊／相鄰區間並裁剪至有效索引，避免重複遮罩或索引偏移
        List<TextSpan> merged = mergeSpans(spans, originalContent.length());
        if (merged.isEmpty()) {
            return originalContent;
        }

        // 步驟 3：以游標 cursor 單趟由左至右重組文本，依序交錯寫入「安全原文」與「去敏片段」
        StringBuilder result = new StringBuilder(originalContent.length());
        int cursor = 0;
        for (TextSpan span : merged) {
            // 若當前游標與下一個機敏區間起點之間有非機敏文字，先原樣複製保留
            if (span.startIndex() > cursor) {
                result.append(originalContent, cursor, span.startIndex());
            }
            // 擷取機敏區段明文，依指定模式執行無金鑰不可逆遮罩後寫入結果
            String secretSegment = originalContent.substring(span.startIndex(), span.endIndex());
            result.append(maskSegment(secretSegment, maskingMode));
            // 將游標推進至本機敏區間結尾（半開區間 endIndex 即下一個未處理字元位置）
            cursor = span.endIndex();
        }
        // 若最後一個機敏區間之後尚有剩餘原文，補齊至結果尾端
        if (cursor < originalContent.length()) {
            result.append(originalContent, cursor, originalContent.length());
        }
        return result.toString();
    }

    /**
     * 針對單一機敏片段執行指定模式的不可逆遮罩。
     * <p>
     * 依據 {@link MaskingMode} 派發至三種無金鑰去敏演算法：
     * <ul>
     *   <li>{@link MaskingMode#PARTIAL_MASK}：保留少量首尾字元供人工核對，中間區段以 {@code *} 遮蔽。</li>
     *   <li>{@link MaskingMode#FULL_REDACT}：統一替換為固定標記 {@value #REDACTED_TOKEN}，完全隱藏長度特徵。</li>
     *   <li>{@link MaskingMode#ONE_WAY_HASH}：計算不可逆 SHA-256 雜湊並截斷輸出 {@code [HASH:<12碼>]}。</li>
     * </ul>
     *
     * @param rawSegment  單筆命中之原始機敏片段
     * @param maskingMode 不可逆遮罩模式
     * @return 遮罩後的去敏字串
     */
    public String maskSegment(String rawSegment, MaskingMode maskingMode) {
        Objects.requireNonNull(maskingMode, "maskingMode must not be null");
        // 防禦性處理：空字串或 null 一律回傳標準全遮蔽標記，不暴露空值異常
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
     * 依機敏分類之風險等級將單筆命中明文轉為零明文稽核證據片段。
     * <p>
     * 統一收斂全系統所有偵測引擎（RE2/J、Aho-Corasick、未來 EDM／NER）的證據去敏規則：
     * 私鑰（{@link SensitivityType#PRIVATE_KEY}）與資料庫連線字串（{@link SensitivityType#CONNECTION_STRING}）
     * 風險極高，一律採全遮蔽（{@link MaskingMode#FULL_REDACT}）；其餘分類一律採部分遮罩（{@link MaskingMode#PARTIAL_MASK}）。
     *
     * @param type        命中的機敏資料分類
     * @param matchedText 命中的原始字串片段
     * @return 格式為 {@code "<分類代碼>:<去敏片段>"} 的安全證據字串
     */
    public String buildMaskedSnippet(SensitivityType type, String matchedText) {
        Objects.requireNonNull(type, "type must not be null");
        MaskingMode mode = (type == SensitivityType.PRIVATE_KEY || type == SensitivityType.CONNECTION_STRING)
                ? MaskingMode.FULL_REDACT
                : MaskingMode.PARTIAL_MASK;
        return type.name() + ":" + maskSegment(matchedText, mode);
    }

    /**
     * 合併重疊或相鄰之字元區間，並裁剪至有效文本長度範圍內。
     * <p>
     * <strong>演算法步驟</strong>：
     * <ol>
     *   <li><strong>邊界裁剪與清理</strong>：過濾 {@code null}，並以 Java 21 {@link Math#clamp(long, int, int)}
     *       將每筆半開區間 {@code [startIndex, endIndex)} 安全限制於 {@code [0, textLength]} 範圍內，
     *       捨棄無效或空長度區間（{@code end <= start}）。</li>
     *   <li><strong>穩定排序</strong>：依起點 {@code startIndex} 升冪排列；起點相同時依終點 {@code endIndex}
     *       降冪排列，確保較長區間排在前面便於吸收被包含的子區間。</li>
     *   <li><strong>線性掃描合併（Sweep-Line）</strong>：若下一區間起點小於或等於當前區間終點
     *       （重疊或首尾緊鄰，例如 {@code [2, 5)} 與 {@code [5, 8)}），即合併為單一連續區間，
     *       避免後續字串替換發生索引偏移或重複遮罩。</li>
     * </ol>
     *
     * @param spans      原始命中區間清單（可未排序、含重疊或超出文本邊界）
     * @param textLength 原始文本總長度
     * @return 排序後且互不重疊、皆位於有效範圍內之合併區間清單
     */
    public List<TextSpan> mergeSpans(List<TextSpan> spans, int textLength) {
        if (spans == null || spans.isEmpty() || textLength <= 0) {
            return List.of();
        }

        // 步驟 1：過濾無效元素並使用 Math.clamp 將所有索引安全裁剪至 [0, textLength]
        List<TextSpan> valid = new ArrayList<>();
        for (TextSpan span : spans) {
            if (span == null) {
                continue;
            }
            // 因前置已確保 textLength > 0，0 <= textLength 必定成立；起點裁剪後 start <= textLength 亦必定成立
            int start = Math.clamp(span.startIndex(), 0, textLength);
            int end = Math.clamp(span.endIndex(), start, textLength);
            // 僅保留具備實質字元長度之合法半開區間 [start, end)
            if (end > start) {
                valid.add(new TextSpan(start, end));
            }
        }
        if (valid.isEmpty()) {
            return List.of();
        }

        // 步驟 2：先依起點升冪排序；起點相同時依終點降冪排序（長區間優先）
        valid.sort(Comparator.comparingInt(TextSpan::startIndex)
                .thenComparing(Comparator.comparingInt(TextSpan::endIndex).reversed()));

        // 步驟 3：單趟線性掃描合併所有重疊或首尾相鄰之區間
        List<TextSpan> merged = new ArrayList<>();
        TextSpan current = valid.getFirst();
        for (int i = 1; i < valid.size(); i++) {
            TextSpan next = valid.get(i);
            if (next.startIndex() <= current.endIndex()) {
                // 兩區間重疊或緊鄰：保留原起點並將終點延伸至兩者較大值
                current = new TextSpan(current.startIndex(), Math.max(current.endIndex(), next.endIndex()));
            } else {
                // 與下一區間存在間隔：結算當前區間並切換至下一區間
                merged.add(current);
                current = next;
            }
        }
        // 補上最後一筆尚未結算的區間
        merged.add(current);
        return merged;
    }

    /**
     * 依機敏片段長度執行分級部分遮罩，在兼顧辨識核對性與資料最小揭露原則下隱藏核心區段。
     * <p>
     * <strong>長度分級規則</strong>：
     * <ul>
     *   <li>長度 {@code <= 4}：全部字元以 {@code *} 取代（例：{@code 極機密} → {@code ***}），避免短詞幾乎全露。</li>
     *   <li>長度 {@code 5 ~ 7}：僅保留首尾各 1 碼（例：{@code 僅供內部使用} → {@code 僅****用}）。</li>
     *   <li>長度 {@code >= 8}：保留前 3 碼與後 3 碼（例：{@code A123456789} → {@code A12****789}）。</li>
     * </ul>
     *
     * @param segment 單筆非空機敏原文片段
     * @return 部分遮罩後的不可逆去敏字串
     */
    private static String partialMask(String segment) {
        int length = segment.length();
        // 極短片段（<= 4 字）若保留首尾將揭露過多資訊，一律全數遮蔽為星號
        if (length <= 4) {
            return "*".repeat(length);
        }
        // 長字串保留前後各 3 碼供業務核對；中短字串（5~7 字）僅保留首尾各 1 碼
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

    /**
     * 以無金鑰 SHA-256 單向雜湊將機敏片段轉為不可逆識別代號。
     * <p>
     * 輸出格式為 {@code [HASH:<前12碼小寫十六進位雜湊>]}，無法由雜湊反推原始明文，
     * 但相同機敏值會產生一致雜湊，方便稽核追蹤或下游去識別化關聯分析。
     *
     * @param segment 單筆非空機敏原文片段
     * @return 格式為 {@code [HASH:<12碼十六進位>]} 的單向雜湊代號
     * @throws IllegalStateException 若執行期 JVM 缺少標準 SHA-256 演算法時拋出
     */
    private static String oneWayHash(String segment) {
        try {
            // 以 UTF-8 編碼確保跨作業系統與中英文混排皆產生一致雜湊結果
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(segment.getBytes(StandardCharsets.UTF_8));
            // 轉為十六進位字串並擷取前 12 碼作為精簡不可逆識別標記
            String hex = HexFormat.of().formatHex(hashed);
            return "[HASH:" + hex.substring(0, HASH_PREFIX_LENGTH) + "]";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable in JVM", e);
        }
    }
}
