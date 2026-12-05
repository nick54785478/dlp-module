package com.dlp.infrastructure.engine.detection.edm;

import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.engine.shared.EdmIndexConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * EDM 智慧分詞與原文區間對齊器（Token Extractor）。
 * <p>
 * 負責從待掃描文本中切出所有候選比對詞彙，並精準保留每個詞在原文中的半開區間
 * {@code [startIndex, endIndex)}，供後續遮罩引擎無偏差替換：
 * <ol>
 *   <li><strong>英數與識別碼分詞</strong>：支援半形／全形英數、Email、帶連字號單號與中英文無空白混排邊界。</li>
 *   <li><strong>空白分隔數字組</strong>：當啟用 {@code stripSeparators} 時，額外辨識以空白分隔之卡號／電話號碼
 *       （例如 {@code 4532 0151 1283 0366}）。</li>
 *   <li><strong>中文滑動視窗（選配）</strong>：當啟用 {@code enableCjkNgram} 時，針對連續漢字區段產生
 *       {@code cjkMinLen ~ cjkMaxLen} 長度候選詞，支援純中文 VIP 姓名精準比對。</li>
 * </ol>
 */
final class EdmTokenizer {

    /**
     * 空白分隔之多段數字識別碼（如 4-4-4-4 卡號或 09xx xxx xxx 手機號）
     */
    private static final Pattern SPACED_DIGIT_GROUP_PATTERN =
            Pattern.compile("\\d{3,4}(?: \\d{3,4}){2,3}");

    /**
     * 單一候選分詞及其在原文中的精準字元區間。
     *
     * @param rawText 原文片段
     * @param span    半開字元區間 {@code [startIndex, endIndex)}
     */
    record TokenCandidate(String rawText, TextSpan span) {
    }

    private EdmTokenizer() {
    }

    /**
     * 依據 EDM 設定對待掃描文本依序執行最多三類分詞策略，產出候選比對項目清單。
     *
     * @param content 待掃描純文字內容
     * @param config  EDM 索引與分詞設定
     * @return 候選分詞與對應原文區間清單（保留原始半開區間供遮罩對齊）
     */
    static List<TokenCandidate> tokenize(String content, EdmIndexConfig config) {
        Objects.requireNonNull(config, "config must not be null");
        if (content == null || content.isEmpty()) {
            return List.of();
        }
        List<TokenCandidate> candidates = new ArrayList<>();
        // 策略 1（常駐）：單趟擷取半形／全形英數識別碼、Email 與連字號編號
        extractIdentifierTokens(content, config, candidates);
        // 策略 2（啟用去分隔符時）：額外擷取以單一空白分隔之多段數字（如信用卡或手機號）
        if (config.stripSeparators()) {
            extractSpacedDigitGroups(content, config, candidates);
        }
        // 策略 3（選配開啟時）：對連續漢字產生滑動視窗 N-gram，支援純中文 VIP 姓名比對
        if (config.enableCjkNgram()) {
            extractCjkNgrams(content, config, candidates);
        }
        return candidates;
    }

    /**
     * 單趟掃描擷取半形／全形英數與結構化識別碼（支援 Email、連字號編號與中英緊鄰邊界）。
     *
     * @param content 待掃描純文字內容
     * @param config  EDM 分詞設定（取 {@code stripSeparators} 與 {@code minTokenLength}）
     * @param out     候選分詞輸出清單
     */
    private static void extractIdentifierTokens(
            String content,
            EdmIndexConfig config,
            List<TokenCandidate> out
    ) {
        int length = content.length();
        int i = 0;
        while (i < length) {
            // 跳過非識別碼起始字元（例如空白、標點符號或中文漢字）
            if (!isTokenStartChar(content.charAt(i))) {
                i++;
                continue;
            }
            int start = i;
            i++;
            // 向後延伸納入所有合法識別碼本體字元（英數與 - _ . @ +）
            while (i < length && isTokenBodyChar(content.charAt(i))) {
                i++;
            }
            // 裁剪尾端誤黏附的句尾標點（如 "vip.ceo@corp.tw." 裁剪為 "vip.ceo@corp.tw"）
            int end = trimTrailingSeparators(content, start, i);
            if (end > start) {
                String raw = content.substring(start, end);
                // 以正規化後的實際長度過濾短碼雜訊（避免高頻短字大量計算 SHA-256）
                String normalized = EdmTokenNormalizer.normalize(raw, config.stripSeparators());
                if (normalized.length() >= config.minTokenLength()) {
                    out.add(new TokenCandidate(raw, new TextSpan(start, end)));
                }
            }
        }
    }

    /**
     * 擷取以單一空白分隔之多組數字（如信用卡 {@code 4532 0151 1283 0366} 或手機 {@code 0912 345 678}），
     * 確保啟用 {@code stripSeparators} 時不受空白格式切散而漏報。
     *
     * @param content 待掃描純文字內容
     * @param config  EDM 分詞設定
     * @param out     候選分詞輸出清單
     */
    private static void extractSpacedDigitGroups(
            String content,
            EdmIndexConfig config,
            List<TokenCandidate> out
    ) {
        Matcher matcher = SPACED_DIGIT_GROUP_PATTERN.matcher(content);
        while (matcher.find()) {
            int start = matcher.start();
            int end = matcher.end();
            String raw = content.substring(start, end);
            String normalized = EdmTokenNormalizer.normalize(raw, true);
            if (normalized.length() >= config.minTokenLength()) {
                out.add(new TokenCandidate(raw, new TextSpan(start, end)));
            }
        }
    }

    /**
     * 掃描所有連續中文漢字區段，並交由 {@link #emitNgramsForHanRun} 產生 {@code cjkMinLen ~ cjkMaxLen}
     * 滑動視窗候選詞，支援純中文 VIP 姓名精準比對。
     *
     * @param content 待掃描純文字內容
     * @param config  EDM 分詞設定（取 {@code cjkMinLen} 與 {@code cjkMaxLen}）
     * @param out     候選分詞輸出清單
     */
    private static void extractCjkNgrams(
            String content,
            EdmIndexConfig config,
            List<TokenCandidate> out
    ) {
        int length = content.length();
        int i = 0;
        while (i < length) {
            if (!isHanChar(content.charAt(i))) {
                i++;
                continue;
            }
            // 定位一段連續漢字區間 [runStart, runEnd)
            int runStart = i;
            while (i < length && isHanChar(content.charAt(i))) {
                i++;
            }
            int runEnd = i;
            emitNgramsForHanRun(content, runStart, runEnd, config.cjkMinLen(), config.cjkMaxLen(), out);
        }
    }

    /**
     * 針對單一段連續漢字區間 {@code [runStart, runEnd)}，由長到短產出所有合法長度之滑動視窗子字串。
     *
     * @param content  原始全文內容
     * @param runStart 連續漢字起點索引（含）
     * @param runEnd   連續漢字終點索引（不含）
     * @param minLen   最小視窗字數（至少為 2）
     * @param maxLen   最大視窗字數（例如 4，涵蓋常見中文複姓與四字姓名）
     * @param out      候選分詞輸出清單
     */
    private static void emitNgramsForHanRun(
            String content,
            int runStart,
            int runEnd,
            int minLen,
            int maxLen,
            List<TokenCandidate> out
    ) {
        int runLength = runEnd - runStart;
        if (runLength < minLen) {
            return;
        }
        int effectiveMax = Math.min(maxLen, runLength);
        for (int pos = runStart; pos <= runEnd - minLen; pos++) {
            int maxPossible = Math.min(effectiveMax, runEnd - pos);
            // 由較長視窗往較短視窗產出，配合後續最長優先去重保留最完整姓名命中
            for (int len = maxPossible; len >= minLen; len--) {
                int end = pos + len;
                out.add(new TokenCandidate(content.substring(pos, end), new TextSpan(pos, end)));
            }
        }
    }

    /**
     * 去除識別碼尾端誤納入的非英數符號（例如句尾句點 {@code alice@corp.tw.} 或連字號）。
     *
     * @param content 原始全文內容
     * @param start   識別碼起始索引（含）
     * @param end     原始掃描結束索引（不含）
     * @return 裁剪尾端符號後之有效結束索引（不含）
     */
    private static int trimTrailingSeparators(String content, int start, int end) {
        int trimmedEnd = end;
        while (trimmedEnd > start && !isTokenStartChar(content.charAt(trimmedEnd - 1))) {
            trimmedEnd--;
        }
        return trimmedEnd;
    }

    /**
     * 判斷字元是否為半形（{@code 0-9, A-Z, a-z}）或全形（{@code ０-９, Ａ-Ｚ, ａ-ｚ}）英數字。
     *
     * @param ch 待檢測字元
     * @return {@code true} 表示可作為識別碼起點或合法結尾字元
     */
    private static boolean isTokenStartChar(char ch) {
        return (ch >= '0' && ch <= '9')
                || (ch >= 'A' && ch <= 'Z')
                || (ch >= 'a' && ch <= 'z')
                || (ch >= '\uFF10' && ch <= '\uFF19')
                || (ch >= '\uFF21' && ch <= '\uFF3A')
                || (ch >= '\uFF41' && ch <= '\uFF5A');
    }

    /**
     * 判斷字元是否可出現於識別碼內部（包含半形／全形英數與 Email／客編常見分隔符 {@code - _ . @ +}）。
     *
     * @param ch 待檢測字元
     * @return {@code true} 表示可作為識別碼內部延伸字元
     */
    private static boolean isTokenBodyChar(char ch) {
        return isTokenStartChar(ch)
                || ch == '-' || ch == '_' || ch == '.' || ch == '@' || ch == '+';
    }

    /**
     * 判斷字元是否為中文漢字（Unicode {@code HAN} Script，涵蓋繁簡體常用與擴展漢字）。
     *
     * @param ch 待檢測字元
     * @return {@code true} 表示為漢字字元
     */
    private static boolean isHanChar(char ch) {
        return Character.UnicodeScript.of(ch) == Character.UnicodeScript.HAN;
    }
}
