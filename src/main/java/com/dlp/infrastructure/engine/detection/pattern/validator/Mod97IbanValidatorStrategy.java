package com.dlp.infrastructure.engine.detection.pattern.validator;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 參數化國際銀行帳號 ISO 7064 Mod 97-10 檢核策略（{@code MOD97_IBAN}）。
 * <p>
 * 涵蓋歐盟與全球 80+ 國家 IBAN 銀行帳號檢核（移位前 4 碼至尾端、字母 A=10..Z=35 展開後計算 {@code mod 97 == 1}），
 * 可透過 {@code validatorConfig} 選擇性限定允許之國家碼清單與長度範圍。
 */
public final class Mod97IbanValidatorStrategy implements PatternValidatorStrategy {

    public static final String CODE = "MOD97_IBAN";
    public static final String KEY_ALLOWED_COUNTRIES = "allowedCountries";
    public static final String KEY_MIN_LENGTH = "minLength";
    public static final String KEY_MAX_LENGTH = "maxLength";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String description() {
        return "國際銀行帳號 ISO 7064 Mod 97-10（IBAN）檢核器，可配置國家碼白名單與長度上下限";
    }

    @Override
    public Map<String, String> configSchema() {
        return Map.of(
                KEY_ALLOWED_COUNTRIES, "string[] (optional), e.g. [\"DE\",\"FR\",\"GB\"]",
                KEY_MIN_LENGTH, "integer (optional, default 15)",
                KEY_MAX_LENGTH, "integer (optional, default 34)"
        );
    }

    @Override
    public void validateConfig(Map<String, Object> config) {
        parseSpec(config);
    }

    @Override
    public Predicate<String> create(Map<String, Object> config) {
        IbanSpec spec = parseSpec(config);
        return value -> isValidIban(value, spec);
    }

    private static boolean isValidIban(String raw, IbanSpec spec) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        StringBuilder cleaned = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (!Character.isWhitespace(ch) && ch != '-') {
                cleaned.append(Character.toUpperCase(ch));
            }
        }
        String iban = cleaned.toString();
        if (iban.length() < spec.minLength() || iban.length() > spec.maxLength() || iban.length() < 5) {
            return false;
        }
        String country = iban.substring(0, 2);
        if (!isAsciiLetter(country.charAt(0)) || !isAsciiLetter(country.charAt(1))) {
            return false;
        }
        if (!spec.allowedCountries().isEmpty() && !spec.allowedCountries().contains(country)) {
            return false;
        }
        if (!Character.isDigit(iban.charAt(2)) || !Character.isDigit(iban.charAt(3))) {
            return false;
        }

        // ISO 7064 Mod 97-10：將前 4 碼移至尾端，逐字元流式計算 mod 97（不需配置大整數）
        String rearranged = iban.substring(4) + iban.substring(0, 4);
        int remainder = 0;
        for (int i = 0; i < rearranged.length(); i++) {
            char ch = rearranged.charAt(i);
            if (ch >= '0' && ch <= '9') {
                remainder = (remainder * 10 + (ch - '0')) % 97;
            } else if (ch >= 'A' && ch <= 'Z') {
                int expanded = ch - 'A' + 10;
                remainder = (remainder * 100 + expanded) % 97;
            } else {
                return false;
            }
        }
        return remainder == 1;
    }

    private static boolean isAsciiLetter(char ch) {
        return ch >= 'A' && ch <= 'Z';
    }

    private static IbanSpec parseSpec(Map<String, Object> config) {
        int minLen = ValidatorConfigHelper.optionalInt(config, KEY_MIN_LENGTH, 15);
        int maxLen = ValidatorConfigHelper.optionalInt(config, KEY_MAX_LENGTH, 34);
        if (minLen < 5 || maxLen < minLen || maxLen > 64) {
            throw new IllegalArgumentException("Invalid IBAN minLength/maxLength bounds");
        }
        List<String> countriesRaw = ValidatorConfigHelper.optionalStringList(config, KEY_ALLOWED_COUNTRIES);
        Set<String> allowed = new HashSet<>();
        for (String country : countriesRaw) {
            String upper = country.trim().toUpperCase(Locale.ROOT);
            if (upper.length() != 2 || !isAsciiLetter(upper.charAt(0)) || !isAsciiLetter(upper.charAt(1))) {
                throw new IllegalArgumentException("Invalid ISO country code in allowedCountries: " + country);
            }
            allowed.add(upper);
        }
        return new IbanSpec(Set.copyOf(allowed), minLen, maxLen);
    }

    private record IbanSpec(Set<String> allowedCountries, int minLength, int maxLength) {
    }
}
