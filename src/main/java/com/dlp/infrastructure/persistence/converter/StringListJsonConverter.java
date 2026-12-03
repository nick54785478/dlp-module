package com.dlp.infrastructure.persistence.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.ArrayList;
import java.util.List;

/**
 * 字串清單與 JSON 陣列欄位之 JPA 雙向轉換器。
 * <p>
 * 將 {@code List<String>} 序列化為標準 JSON 陣列字串儲存於資料庫欄位中（例如 {@code ["TW_NATIONAL_ID","EMAIL"]}），
 * 完整保留中文、逗號、引號與反斜線等字元，且不綁定特定資料庫的原生 JSON 型別，
 * 確保在 H2、PostgreSQL、MySQL 等環境間具備一致的可攜性。
 */
@Converter
public class StringListJsonConverter implements AttributeConverter<List<String>, String> {

    /**
     * 將字串清單轉換為 JSON 陣列字串以寫入資料庫欄位。
     *
     * @param attribute 待寫入的字串清單（可為 null 或空清單）
     * @return JSON 陣列字串（空或 null 時回傳 {@code "[]"}）
     */
    @Override
    public String convertToDatabaseColumn(List<String> attribute) {
        if (attribute == null || attribute.isEmpty()) {
            return "[]";
        }
        StringBuilder builder = new StringBuilder();
        builder.append('[');
        for (int i = 0; i < attribute.size(); i++) {
            if (i > 0) {
                builder.append(',');
            }
            String item = attribute.get(i);
            if (item == null) {
                builder.append("null");
            } else {
                builder.append('"').append(escapeJson(item)).append('"');
            }
        }
        builder.append(']');
        return builder.toString();
    }

    /**
     * 將資料庫中的 JSON 陣列字串還原為可變 {@code List<String>}。
     *
     * @param dbData 資料庫欄位原始字串
     * @return 還原後的字串清單
     */
    @Override
    public List<String> convertToEntityAttribute(String dbData) {
        List<String> result = new ArrayList<>();
        if (dbData == null || dbData.isBlank()) {
            return result;
        }
        String trimmed = dbData.trim();
        if (trimmed.length() < 2 || trimmed.charAt(0) != '[' || trimmed.charAt(trimmed.length() - 1) != ']') {
            throw new IllegalArgumentException("Invalid JSON array format in database column: " + dbData);
        }
        int index = 1;
        int end = trimmed.length() - 1;
        while (index < end) {
            while (index < end && (Character.isWhitespace(trimmed.charAt(index)) || trimmed.charAt(index) == ',')) {
                index++;
            }
            if (index >= end) {
                break;
            }
            if (trimmed.charAt(index) == '"') {
                index++;
                StringBuilder item = new StringBuilder();
                while (index < end) {
                    char ch = trimmed.charAt(index);
                    if (ch == '\\' && index + 1 < end) {
                        char next = trimmed.charAt(index + 1);
                        switch (next) {
                            case '"' -> item.append('"');
                            case '\\' -> item.append('\\');
                            case 'n' -> item.append('\n');
                            case 'r' -> item.append('\r');
                            case 't' -> item.append('\t');
                            default -> item.append(next);
                        }
                        index += 2;
                    } else if (ch == '"') {
                        index++;
                        break;
                    } else {
                        item.append(ch);
                        index++;
                    }
                }
                result.add(item.toString());
            } else if (trimmed.startsWith("null", index)) {
                index += 4;
            } else {
                throw new IllegalArgumentException("Unexpected token in JSON array at index " + index);
            }
        }
        return result;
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
}
