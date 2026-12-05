package com.dlp.infrastructure.engine.detection.pattern.validator;

import java.util.Map;
import java.util.function.Predicate;

/**
 * 參數化 Luhn 模數檢核策略（{@code LUHN}）。
 * <p>
 * 預設驗證標準 13～19 碼信用卡號並排除全同重複數字，同時支援透過 {@code validatorConfig}
 * 調整位數範圍與重複字元排除開關，以複用於 IMEI、企業會員卡號等其他 Luhn 編號。
 */
public final class LuhnValidatorStrategy implements PatternValidatorStrategy {

    public static final String CODE = "LUHN";
    public static final String KEY_MIN_DIGITS = "minDigits";
    public static final String KEY_MAX_DIGITS = "maxDigits";
    public static final String KEY_REJECT_ALL_SAME = "rejectAllSame";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String description() {
        return "參數化 Luhn 模數檢核器（信用卡號、IMEI 與各類金融卡號通用）";
    }

    @Override
    public Map<String, String> configSchema() {
        return Map.of(
                KEY_MIN_DIGITS, "integer (optional, default 13)",
                KEY_MAX_DIGITS, "integer (optional, default 19)",
                KEY_REJECT_ALL_SAME, "boolean (optional, default true)"
        );
    }

    @Override
    public void validateConfig(Map<String, Object> config) {
        parseSpec(config);
    }

    @Override
    public Predicate<String> create(Map<String, Object> config) {
        LuhnSpec spec = parseSpec(config);
        return value -> isValidLuhn(value, spec);
    }

    private static boolean isValidLuhn(String raw, LuhnSpec spec) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        StringBuilder digits = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= '0' && ch <= '9') {
                digits.append(ch);
            } else if (ch != '-' && ch != ' ') {
                return false;
            }
        }
        int len = digits.length();
        if (len < spec.minDigits() || len > spec.maxDigits()) {
            return false;
        }
        if (spec.rejectAllSame()) {
            char first = digits.charAt(0);
            boolean allSame = true;
            for (int i = 1; i < len; i++) {
                if (digits.charAt(i) != first) {
                    allSame = false;
                    break;
                }
            }
            if (allSame) {
                return false;
            }
        }
        int sum = 0;
        boolean alternate = false;
        for (int i = len - 1; i >= 0; i--) {
            int digit = digits.charAt(i) - '0';
            if (alternate) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            alternate = !alternate;
        }
        return sum % 10 == 0;
    }

    private static LuhnSpec parseSpec(Map<String, Object> config) {
        int minDigits = ValidatorConfigHelper.optionalInt(config, KEY_MIN_DIGITS, 13);
        int maxDigits = ValidatorConfigHelper.optionalInt(config, KEY_MAX_DIGITS, 19);
        if (minDigits < 2 || maxDigits < minDigits) {
            throw new IllegalArgumentException("Invalid LUHN minDigits/maxDigits bounds");
        }
        boolean rejectAllSame = ValidatorConfigHelper.optionalBoolean(config, KEY_REJECT_ALL_SAME, true);
        return new LuhnSpec(minDigits, maxDigits, rejectAllSame);
    }

    private record LuhnSpec(int minDigits, int maxDigits, boolean rejectAllSame) {
    }
}
