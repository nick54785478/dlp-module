package com.dlp.infrastructure.engine.detection.pattern.validator.strategy;

import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.support.ValidatorConfigHelper;

import java.util.Map;
import java.util.function.Predicate;

/**
 * 參數化 Luhn 模數檢核策略（{@code LUHN}）。
 * <p>
 * 預設驗證標準 13～19 碼信用卡號並排除全同重複數字（如 {@code 0000-0000-0000-0000}），
 * 同時支援透過 {@code validatorConfig} 調整位數範圍與重複字元排除開關，以複用於 IMEI、企業會員卡號等編號。
 */
public final class LuhnValidatorStrategy implements PatternValidatorStrategy {

    /** 驗證器開放代碼 */
    public static final String CODE = "LUHN";

    /** 設定參數鍵：選填最小數字位數（預設 13） */
    public static final String KEY_MIN_DIGITS = "minDigits";

    /** 設定參數鍵：選填最大數字位數（預設 19） */
    public static final String KEY_MAX_DIGITS = "maxDigits";

    /** 設定參數鍵：選填是否排除全同重複數字（預設 true） */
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

    /**
     * 執行 Luhn 模 10 演算法檢核。
     *
     * @param raw  原始候選字串（僅允許數字、連字號與空白）
     * @param spec 預先解析之 Luhn 檢核規格
     * @return {@code true} 表示長度合法且 Luhn 加總可被 10 整除
     */
    private static boolean isValidLuhn(String raw, LuhnSpec spec) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        // 步驟 1：擷取純數字並拒絕任何非數字／連字號／空白之字元
        String digits = extractAllowedDigits(raw);
        if (digits == null) {
            return false;
        }
        // 步驟 2：檢查數字長度是否落於 [minDigits, maxDigits]
        int len = digits.length();
        if (len < spec.minDigits() || len > spec.maxDigits()) {
            return false;
        }
        // 步驟 3：若啟用防假卡號開關，排除如 0000... 或 9999... 等全同數字
        if (spec.rejectAllSame() && isAllSameDigit(digits)) {
            return false;
        }
        // 步驟 4：由右至左偶數位乘以 2（超過 9 減 9）累加，總和須為 10 的倍數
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

    /**
     * 去除合法分隔符（{@code -} 與空白）並回傳純數字字串；若出現其他字元則回傳 {@code null}。
     */
    private static String extractAllowedDigits(String raw) {
        StringBuilder digits = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= '0' && ch <= '9') {
                digits.append(ch);
            } else if (ch != '-' && ch != ' ') {
                return null;
            }
        }
        return digits.toString();
    }

    /**
     * 判斷純數字字串是否全由同一個數字重複組成。
     */
    private static boolean isAllSameDigit(String digits) {
        char first = digits.charAt(0);
        for (int i = 1; i < digits.length(); i++) {
            if (digits.charAt(i) != first) {
                return false;
            }
        }
        return true;
    }

    /**
     * 解析並驗證 Luhn 位數範圍與防全同重複數字設定。
     */
    private static LuhnSpec parseSpec(Map<String, Object> config) {
        int minDigits = ValidatorConfigHelper.optionalInt(config, KEY_MIN_DIGITS, 13);
        int maxDigits = ValidatorConfigHelper.optionalInt(config, KEY_MAX_DIGITS, 19);
        if (minDigits < 2 || maxDigits < minDigits) {
            throw new IllegalArgumentException("Invalid LUHN minDigits/maxDigits bounds");
        }
        boolean rejectAllSame = ValidatorConfigHelper.optionalBoolean(config, KEY_REJECT_ALL_SAME, true);
        return new LuhnSpec(minDigits, maxDigits, rejectAllSame);
    }

    /**
     * 預解析完成之 Luhn 不可變檢核規格。
     *
     * @param minDigits     允許之最小數字位數
     * @param maxDigits     允許之最大數字位數
     * @param rejectAllSame 是否拒絕全同數字組成之假號碼
     */
    private record LuhnSpec(int minDigits, int maxDigits, boolean rejectAllSame) {
    }
}
