package com.dlp.infrastructure.engine.detection.pattern.validator.strategy;

import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.support.ValidatorConfigHelper;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 參數化國際銀行帳號 ISO 7064 Mod 97-10 檢核策略（{@code MOD97_IBAN}）。
 * <p>
 * 涵蓋歐盟與全球 80+ 國家 IBAN 銀行帳號檢核（將前 4 碼移至尾端、字母 A=10..Z=35 展開後計算 {@code mod 97 == 1}），
 * 可透過 {@code validatorConfig} 選擇性限定允許之國家碼白名單與總長度上下限。
 */
public final class Mod97IbanValidatorStrategy implements PatternValidatorStrategy {

    /** 驗證器開放代碼 */
    public static final String CODE = "MOD97_IBAN";

    /** 設定參數鍵：選填 2 碼 ISO 國家碼白名單 */
    public static final String KEY_ALLOWED_COUNTRIES = "allowedCountries";

    /** 設定參數鍵：選填最小 IBAN 長度（預設 15） */
    public static final String KEY_MIN_LENGTH = "minLength";

    /** 設定參數鍵：選填最大 IBAN 長度（預設 34） */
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

    /**
     * 執行 IBAN 格式、國家碼白名單與 ISO 7064 Mod 97-10 餘數檢核。
     *
     * @param raw  原始候選帳號字串（允許夾雜空白或連字號）
     * @param spec 預先解析之 IBAN 檢核規格
     * @return {@code true} 表示通過所有格式與 Mod 97 數學檢核
     */
    private static boolean isValidIban(String raw, IbanSpec spec) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        // 步驟 1：移除空白與連字號並轉大寫
        String iban = normalizeIban(raw);
        // 步驟 2：檢查長度上下限（至少 5 碼：2 碼國別 + 2 碼檢核位 + 至少 1 碼 BBAN）
        if (iban.length() < spec.minLength() || iban.length() > spec.maxLength() || iban.length() < 5) {
            return false;
        }
        // 步驟 3：驗證前 2 碼為大寫英文字母並符合選填國家白名單，第 3~4 碼須為數字檢核位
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
        // 步驟 4：依 ISO 7064 Mod 97-10 移位並計算餘數，合法 IBAN 餘數恆為 1
        return computeMod97(iban) == 1;
    }

    /**
     * 去除 IBAN 字串中的空白與連字號並統一轉為大寫英數。
     */
    private static String normalizeIban(String raw) {
        StringBuilder cleaned = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (!Character.isWhitespace(ch) && ch != '-') {
                cleaned.append(Character.toUpperCase(ch));
            }
        }
        return cleaned.toString();
    }

    /**
     * 以流式模數運算計算 ISO 7064 Mod 97-10 餘數（將前 4 碼移至尾端，A=10..Z=35 展開，避免配置 {@code BigInteger}）。
     *
     * @param iban 正規化後之大寫 IBAN 字串
     * @return 模 97 餘數；若遇非法非英數字元則回傳 {@code -1}
     */
    private static int computeMod97(String iban) {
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
                return -1;
            }
        }
        return remainder;
    }

    private static boolean isAsciiLetter(char ch) {
        return ch >= 'A' && ch <= 'Z';
    }

    /**
     * 解析並驗證 IBAN 國家白名單與長度上下限設定。
     */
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

    /**
     * 預解析完成之 IBAN 檢核不可變規格。
     *
     * @param allowedCountries 允許之 2 碼 ISO 國家碼集合（空集合表示不限國家）
     * @param minLength        允許之最小字元長度
     * @param maxLength        允許之最大字元長度
     */
    private record IbanSpec(Set<String> allowedCountries, int minLength, int maxLength) {
    }
}
