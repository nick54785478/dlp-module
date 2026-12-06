package com.dlp.infrastructure.external.semantic.support;

import com.dlp.infrastructure.external.semantic.model.SemanticReviewVerdict;
import com.dlp.infrastructure.external.semantic.model.SemanticReviewVerdict.SemanticCategory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ollama {@code /api/chat} 請求組裝與結構化 JSON 回應解析器（Pure Java，零第三方 JSON 版本耦合）。
 * <p>
 * 支援標準 JSON 字串轉義與 Unicode 十六進位跳脫序列，並容錯剝除模型偶爾附帶之
 * Markdown 程式碼圍欄（{@code ```json ... ```}），確保本地小模型回應可穩定還原為
 * {@link SemanticReviewVerdict}。
 */
public final class SemanticReviewJsonCodec {

    private SemanticReviewJsonCodec() {
    }

    /**
     * 組裝 Ollama {@code POST /api/chat} 非串流 JSON 請求本文（開啟 {@code format: "json"} 強制結構化輸出）。
     *
     * @param model        本地模型名稱
     * @param systemPrompt 系統指令（含防 Prompt Injection 與 JSON 輸出契約）
     * @param userPrompt   使用者待檢內容（包裹於隨機邊界標籤內）
     * @param temperature  推論採樣溫度
     * @return 標準 UTF-8 JSON 字串
     */
    public static String buildChatRequestBody(
            String model,
            String systemPrompt,
            String userPrompt,
            double temperature
    ) {
        return "{"
                + "\"model\":" + quote(model) + ","
                + "\"stream\":false,"
                + "\"format\":\"json\","
                + "\"options\":{\"temperature\":" + temperature + "},"
                + "\"messages\":["
                + "{\"role\":\"system\",\"content\":" + quote(systemPrompt) + "},"
                + "{\"role\":\"user\",\"content\":" + quote(userPrompt) + "}"
                + "]"
                + "}";
    }

    /**
     * 解析 Ollama {@code /api/chat} HTTP 回應本文並還原為 {@link SemanticReviewVerdict}。
     *
     * @param rawHttpBody Ollama 回傳之完整 JSON 字串
     * @return 解析後之語意風險判定結果
     * @throws IllegalArgumentException 當回應缺少必要欄位或 JSON 語法不合法時拋出
     */
    public static SemanticReviewVerdict parseOllamaChatResponse(String rawHttpBody) {
        if (rawHttpBody == null || rawHttpBody.isBlank()) {
            throw new IllegalArgumentException("Ollama response body must not be blank");
        }
        Map<String, Object> root = parseJsonObject(rawHttpBody);
        Object messageObj = root.get("message");
        Map<String, Object> verdictMap;
        if (messageObj instanceof Map<?, ?> messageMap && messageMap.get("content") instanceof String contentJson) {
            verdictMap = parseJsonObject(stripMarkdownFences(contentJson));
        } else if (root.containsKey("sensitive")) {
            verdictMap = root;
        } else {
            throw new IllegalArgumentException("Ollama response missing message.content JSON payload");
        }
        return toVerdict(verdictMap);
    }

    private static SemanticReviewVerdict toVerdict(Map<String, Object> map) {
        Object sensitiveRaw = map.get("sensitive");
        if (!(sensitiveRaw instanceof Boolean sensitive)) {
            throw new IllegalArgumentException("Semantic verdict missing boolean field 'sensitive'");
        }
        double confidence = extractDouble(map.get("confidence"), sensitive ? 0.80 : 0.0);
        String rawCategory = map.get("category") == null ? null : String.valueOf(map.get("category"));
        String excerpt = map.get("excerpt") == null ? "" : String.valueOf(map.get("excerpt"));
        String reason = map.get("reason") == null ? "" : String.valueOf(map.get("reason"));
        return new SemanticReviewVerdict(
                sensitive,
                confidence,
                SemanticCategory.fromRaw(rawCategory, sensitive),
                excerpt,
                reason
        );
    }

    private static double extractDouble(Object raw, double fallback) {
        if (raw instanceof Number number) {
            return number.doubleValue();
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static String stripMarkdownFences(String rawContent) {
        String trimmed = rawContent.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                return trimmed.substring(firstNewline + 1, lastFence).trim();
            }
        }
        int firstBrace = trimmed.indexOf('{');
        int lastBrace = trimmed.lastIndexOf('}');
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return trimmed.substring(firstBrace, lastBrace + 1);
        }
        return trimmed;
    }

    static String quote(String value) {
        String safe = value == null ? "" : value;
        StringBuilder sb = new StringBuilder(safe.length() + 16);
        sb.append('"');
        for (int i = 0; i < safe.length(); i++) {
            char ch = safe.charAt(i);
            switch (ch) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        sb.append(String.format("\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseJsonObject(String json) {
        JsonReader reader = new JsonReader(json);
        Object value = reader.parseValue();
        reader.skipWhitespace();
        if (!reader.isAtEnd() || !(value instanceof Map<?, ?> rawMap)) {
            throw new IllegalArgumentException("Expected valid JSON object");
        }
        return (Map<String, Object>) rawMap;
    }

    private static final class JsonReader {
        private final String input;
        private int pos;

        private JsonReader(String input) {
            this.input = input;
        }

        private boolean isAtEnd() {
            return pos >= input.length();
        }

        private void skipWhitespace() {
            while (!isAtEnd() && Character.isWhitespace(input.charAt(pos))) {
                pos++;
            }
        }

        private Object parseValue() {
            skipWhitespace();
            if (isAtEnd()) {
                throw new IllegalArgumentException("Unexpected end of JSON input");
            }
            return switch (input.charAt(pos)) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't', 'f' -> parseBoolean();
                case 'n' -> parseNull();
                default -> parseNumber();
            };
        }

        private Map<String, Object> parseObject() {
            expect('{');
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (!isAtEnd() && input.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object val = parseValue();
                map.put(key, val);
                skipWhitespace();
                if (!isAtEnd() && input.charAt(pos) == ',') {
                    pos++;
                } else {
                    expect('}');
                    return map;
                }
            }
        }

        private List<Object> parseArray() {
            expect('[');
            List<Object> list = new ArrayList<>();
            skipWhitespace();
            if (!isAtEnd() && input.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (!isAtEnd() && input.charAt(pos) == ',') {
                    pos++;
                } else {
                    expect(']');
                    return list;
                }
            }
        }

        private String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (!isAtEnd()) {
                char ch = input.charAt(pos++);
                if (ch == '"') {
                    return sb.toString();
                }
                if (ch == '\\' && !isAtEnd()) {
                    appendEscaped(sb, input.charAt(pos++));
                } else {
                    sb.append(ch);
                }
            }
            throw new IllegalArgumentException("Unterminated JSON string");
        }

        private void appendEscaped(StringBuilder sb, char next) {
            switch (next) {
                case '"' -> sb.append('"');
                case '\\' -> sb.append('\\');
                case '/' -> sb.append('/');
                case 'b' -> sb.append('\b');
                case 'f' -> sb.append('\f');
                case 'n' -> sb.append('\n');
                case 'r' -> sb.append('\r');
                case 't' -> sb.append('\t');
                case 'u' -> {
                    if (pos + 4 > input.length()) {
                        throw new IllegalArgumentException("Incomplete unicode escape");
                    }
                    String hex = input.substring(pos, pos + 4);
                    pos += 4;
                    sb.append((char) Integer.parseInt(hex, 16));
                }
                default -> sb.append(next);
            }
        }

        private Boolean parseBoolean() {
            if (input.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (input.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            throw new IllegalArgumentException("Invalid JSON boolean at index " + pos);
        }

        private Object parseNull() {
            if (input.startsWith("null", pos)) {
                pos += 4;
                return null;
            }
            throw new IllegalArgumentException("Invalid JSON null at index " + pos);
        }

        private Number parseNumber() {
            int start = pos;
            if (!isAtEnd() && input.charAt(pos) == '-') {
                pos++;
            }
            while (!isAtEnd() && Character.isDigit(input.charAt(pos))) {
                pos++;
            }
            boolean isDecimal = consumeFractionAndExponent();
            String token = input.substring(start, pos);
            if (token.isEmpty() || "-".equals(token)) {
                throw new IllegalArgumentException("Invalid JSON number at index " + start);
            }
            return isDecimal ? Double.parseDouble(token) : Long.parseLong(token);
        }

        private boolean consumeFractionAndExponent() {
            boolean decimal = false;
            if (!isAtEnd() && input.charAt(pos) == '.') {
                decimal = true;
                pos++;
                while (!isAtEnd() && Character.isDigit(input.charAt(pos))) {
                    pos++;
                }
            }
            if (!isAtEnd() && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
                decimal = true;
                pos++;
                if (!isAtEnd() && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) {
                    pos++;
                }
                while (!isAtEnd() && Character.isDigit(input.charAt(pos))) {
                    pos++;
                }
            }
            return decimal;
        }

        private void expect(char expected) {
            if (isAtEnd() || input.charAt(pos) != expected) {
                throw new IllegalArgumentException("Expected '" + expected + "' at index " + pos);
            }
            pos++;
        }
    }
}
