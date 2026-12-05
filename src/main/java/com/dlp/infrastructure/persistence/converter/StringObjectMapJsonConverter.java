package com.dlp.infrastructure.persistence.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 動態設定映射（{@code Map<String, Object>}）與 JSON 物件欄位之 JPA 雙向轉換器。
 * <p>
 * 支援字串、數值（整數／浮點數）、布林、{@code null}、陣列與巢狀物件序列化／反序列化，
 * 不綁定特定資料庫原生 JSON 型別或外部序列框架版本，確保在 H2、PostgreSQL 與 MySQL 環境間完全可攜。
 */
@Converter
public class StringObjectMapJsonConverter implements AttributeConverter<Map<String, Object>, String> {

    /**
     * 將動態設定映射序列化為標準 JSON 物件字串寫入資料庫。
     *
     * @param attribute 待寫入的參數設定映射（可為 {@code null} 或空 Map）
     * @return JSON 物件字串（空或 {@code null} 回傳 {@code "{}"}）
     */
    @Override
    public String convertToDatabaseColumn(Map<String, Object> attribute) {
        if (attribute == null || attribute.isEmpty()) {
            return "{}";
        }
        StringBuilder sb = new StringBuilder();
        writeValue(sb, attribute);
        return sb.toString();
    }

    /**
     * 將資料庫中的 JSON 物件字串還原為保留鍵序的可變 {@code Map<String, Object>}。
     *
     * @param dbData 資料庫欄位原始 JSON 字串
     * @return 還原後之參數設定映射
     */
    @Override
    public Map<String, Object> convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isBlank()) {
            return new LinkedHashMap<>();
        }
        JsonParser parser = new JsonParser(dbData);
        Object parsed = parser.parseValue();
        parser.skipWhitespace();
        if (!parser.isAtEnd() || !(parsed instanceof Map<?, ?> rawMap)) {
            throw new IllegalArgumentException("Invalid JSON object in database column: " + dbData);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
            result.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return result;
    }

    private static void writeValue(StringBuilder sb, Object value) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof String str) {
            sb.append('"').append(escapeJson(str)).append('"');
        } else if (value instanceof Number || value instanceof Boolean) {
            sb.append(value);
        } else if (value instanceof Map<?, ?> map) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append('"').append(escapeJson(String.valueOf(entry.getKey()))).append("\":");
                writeValue(sb, entry.getValue());
            }
            sb.append('}');
        } else if (value instanceof Iterable<?> iterable) {
            sb.append('[');
            boolean first = true;
            for (Object item : iterable) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                writeValue(sb, item);
            }
            sb.append(']');
        } else {
            sb.append('"').append(escapeJson(String.valueOf(value))).append('"');
        }
    }

    private static String escapeJson(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> escaped.append(ch);
            }
        }
        return escaped.toString();
    }

    private static final class JsonParser {
        private final String input;
        private int pos;

        private JsonParser(String input) {
            this.input = input;
            this.pos = 0;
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
            char ch = input.charAt(pos);
            return switch (ch) {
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
                    char next = input.charAt(pos++);
                    switch (next) {
                        case '"' -> sb.append('"');
                        case '\\' -> sb.append('\\');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        default -> sb.append(next);
                    }
                } else {
                    sb.append(ch);
                }
            }
            throw new IllegalArgumentException("Unterminated JSON string");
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
            boolean isDecimal = false;
            if (!isAtEnd() && input.charAt(pos) == '.') {
                isDecimal = true;
                pos++;
                while (!isAtEnd() && Character.isDigit(input.charAt(pos))) {
                    pos++;
                }
            }
            if (!isAtEnd() && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
                isDecimal = true;
                pos++;
                if (!isAtEnd() && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) {
                    pos++;
                }
                while (!isAtEnd() && Character.isDigit(input.charAt(pos))) {
                    pos++;
                }
            }
            String token = input.substring(start, pos);
            if (token.isEmpty() || "-".equals(token)) {
                throw new IllegalArgumentException("Invalid JSON number at index " + start);
            }
            if (isDecimal) {
                return Double.parseDouble(token);
            }
            long longVal = Long.parseLong(token);
            if (longVal >= Integer.MIN_VALUE && longVal <= Integer.MAX_VALUE) {
                return (int) longVal;
            }
            return longVal;
        }

        private void expect(char expected) {
            if (isAtEnd() || input.charAt(pos) != expected) {
                throw new IllegalArgumentException("Expected '" + expected + "' at index " + pos);
            }
            pos++;
        }
    }
}
