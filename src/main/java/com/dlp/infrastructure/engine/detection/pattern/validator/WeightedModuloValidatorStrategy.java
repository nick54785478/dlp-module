package com.dlp.infrastructure.engine.detection.pattern.validator;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 參數化通用「加權模數檢核碼」策略（{@code WEIGHTED_MODULO}）。
 * <p>
 * 涵蓋絕大多數跨國證號與企業自訂編號之數學檢核碼公式（例如日本 12 碼 My Number、ISBN-13、
 * 條碼與企業自訂加權單號），完全透過 {@code validatorConfig} JSON 動態配置，無須撰寫任何 Java 程式碼：
 * <ul>
 *   <li>{@code weights}：正整數權重陣列（對應各位數乘數）。</li>
 *   <li>{@code modulo}：模數（正整數，例如 {@code 10} 或 {@code 11}）。</li>
 *   <li>{@code checkDigitMode}：檢核模式：
 *     <ul>
 *       <li>{@code MOD_EQUALS_ZERO}：所有位數加權總和 {@code sum % modulo == 0}（weights 長度等於總位數）。</li>
 *       <li>{@code REMAINDER_EQUALS_LAST}：前 N 碼加權總和之餘數 {@code sum % modulo == lastDigit}（weights 長度為總位數 - 1）。</li>
 *       <li>{@code COMPLEMENT}：補數檢核 {@code (modulo - (sum % modulo)) % modulo == lastDigit}（weights 長度為總位數 - 1）。</li>
 *       <li>{@code COMPLEMENT_OR_ZERO_IF_GE_10}：日本 My Number 模式——若 {@code remainder <= 1} 則檢核碼為 {@code 0}，否則為 {@code modulo - remainder}（weights 長度為總位數 - 1）。</li>
 *     </ul>
 *   </li>
 *   <li>{@code stripNonDigits}（選填，預設 {@code true}）：計算前是否自動去除空白與連字號。</li>
 * </ul>
 */
public final class WeightedModuloValidatorStrategy implements PatternValidatorStrategy {

    public static final String CODE = "WEIGHTED_MODULO";
    public static final String KEY_WEIGHTS = "weights";
    public static final String KEY_MODULO = "modulo";
    public static final String KEY_CHECK_DIGIT_MODE = "checkDigitMode";
    public static final String KEY_STRIP_NON_DIGITS = "stripNonDigits";

    private enum CheckDigitMode {
        MOD_EQUALS_ZERO,
        REMAINDER_EQUALS_LAST,
        COMPLEMENT,
        COMPLEMENT_OR_ZERO_IF_GE_10
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String description() {
        return "參數化加權模數檢核碼引擎：純 JSON 設定權重陣列、模數與檢核模式（支援日本 My Number、ISBN 與各類企業檢核碼）";
    }

    @Override
    public Map<String, String> configSchema() {
        return Map.of(
                KEY_WEIGHTS, "integer[] (required, non-empty), e.g. [6,5,4,3,2,7,6,5,4,3,2]",
                KEY_MODULO, "integer (>= 2, required), e.g. 11 or 10",
                KEY_CHECK_DIGIT_MODE, "string (optional, default MOD_EQUALS_ZERO): MOD_EQUALS_ZERO | REMAINDER_EQUALS_LAST | COMPLEMENT | COMPLEMENT_OR_ZERO_IF_GE_10",
                KEY_STRIP_NON_DIGITS, "boolean (optional, default true)"
        );
    }

    @Override
    public void validateConfig(Map<String, Object> config) {
        parseSpec(config);
    }

    @Override
    public Predicate<String> create(Map<String, Object> config) {
        ParsedSpec spec = parseSpec(config);
        return value -> matches(value, spec);
    }

    private boolean matches(String raw, ParsedSpec spec) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        String digits = spec.stripNonDigits() ? extractDigits(raw) : raw.trim();
        int expectedLen = spec.mode() == CheckDigitMode.MOD_EQUALS_ZERO
                ? spec.weights().length
                : spec.weights().length + 1;
        if (digits.length() != expectedLen) {
            return false;
        }
        for (int i = 0; i < digits.length(); i++) {
            char ch = digits.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        int sum = 0;
        for (int i = 0; i < spec.weights().length; i++) {
            sum += (digits.charAt(i) - '0') * spec.weights()[i];
        }
        int remainder = sum % spec.modulo();
        int lastDigit = digits.charAt(digits.length() - 1) - '0';

        return switch (spec.mode()) {
            case MOD_EQUALS_ZERO -> remainder == 0;
            case REMAINDER_EQUALS_LAST -> remainder == lastDigit;
            case COMPLEMENT -> ((spec.modulo() - remainder) % spec.modulo()) == lastDigit;
            case COMPLEMENT_OR_ZERO_IF_GE_10 -> {
                int expected = remainder <= 1 ? 0 : (spec.modulo() - remainder);
                yield expected == lastDigit;
            }
        };
    }

    private static String extractDigits(String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= '0' && ch <= '9') {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    private static ParsedSpec parseSpec(Map<String, Object> config) {
        if (config == null) {
            throw new IllegalArgumentException("validatorConfig is required for WEIGHTED_MODULO validator");
        }
        List<Integer> weightsList = ValidatorConfigHelper.requireIntList(config, KEY_WEIGHTS);
        if (weightsList.isEmpty()) {
            throw new IllegalArgumentException("validatorConfig.weights must not be empty");
        }
        int[] weights = new int[weightsList.size()];
        for (int i = 0; i < weightsList.size(); i++) {
            int w = weightsList.get(i);
            if (w < 0) {
                throw new IllegalArgumentException("validatorConfig.weights must contain non-negative integers");
            }
            weights[i] = w;
        }
        int modulo = ValidatorConfigHelper.requireInt(config, KEY_MODULO);
        if (modulo < 2) {
            throw new IllegalArgumentException("validatorConfig.modulo must be >= 2");
        }
        String modeStr = ValidatorConfigHelper.optionalString(config, KEY_CHECK_DIGIT_MODE, "MOD_EQUALS_ZERO")
                .toUpperCase(Locale.ROOT);
        CheckDigitMode mode;
        try {
            mode = CheckDigitMode.valueOf(modeStr);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported checkDigitMode: " + modeStr, ex);
        }
        boolean stripNonDigits = ValidatorConfigHelper.optionalBoolean(config, KEY_STRIP_NON_DIGITS, true);
        return new ParsedSpec(weights, modulo, mode, stripNonDigits);
    }

    private record ParsedSpec(int[] weights, int modulo, CheckDigitMode mode, boolean stripNonDigits) {
    }
}
