package com.dlp.infrastructure.engine.detection.pattern.validator.strategy;

import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.support.ValidatorConfigHelper;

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

    /**
     * 加權模數檢核碼的比對模式（決定加權總和取餘後，如何與最末碼檢核位元進行比對）。
     */
    private enum CheckDigitMode {
        /** 全位數加權總和須可被模數整除：{@code sum % modulo == 0}（{@code weights.length == 總位數}） */
        MOD_EQUALS_ZERO,
        /** 前 N 碼加權總和除以模數之餘數須等於最末碼：{@code sum % modulo == lastDigit}（{@code weights.length == 總位數 - 1}） */
        REMAINDER_EQUALS_LAST,
        /** 補數模式：{@code (modulo - (sum % modulo)) % modulo == lastDigit}（如 ISBN-13、條碼等，{@code weights.length == 總位數 - 1}） */
        COMPLEMENT,
        /**
         * 補數歸零模式（專用於日本 12 碼 My Number 等 Mod-11 公式）：
         * 當餘數 {@code <= 1} 時（補數為 10 或 11，無法以單一十進位數字表示）檢核碼規定為 {@code 0}；
         * 其餘情況檢核碼為 {@code modulo - remainder}（{@code weights.length == 總位數 - 1}）。
         */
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

    /**
     * 針對單筆候選字串執行加權模數檢核碼驗證。
     *
     * @param raw  正則初篩命中之原始候選字串
     * @param spec 預先解析完成之加權模數規格
     * @return {@code true} 表示通過數學檢核碼驗證；{@code false} 表示為假陽性應予淘汰
     */
    private boolean matches(String raw, ParsedSpec spec) {
        // 步驟 1：排除空值或空白字串
        if (raw == null || raw.isBlank()) {
            return false;
        }
        // 步驟 2：依設定移除連字號、空白等非數字分隔符，或僅去除前後空白
        String digits = spec.stripNonDigits() ? extractDigits(raw) : raw.trim();

        // 步驟 3：檢核位數長度
        // - MOD_EQUALS_ZERO：最後一碼本身也參與加權（權重通常為 1），總長度等於 weights.length
        // - 其餘模式：前 N 碼加權推算最末碼，總長度為 weights.length + 1
        int expectedLen = spec.mode() == CheckDigitMode.MOD_EQUALS_ZERO
                ? spec.weights().length
                : spec.weights().length + 1;
        if (digits.length() != expectedLen) {
            return false;
        }

        // 步驟 4：確認所有字元皆為 ASCII 數字 '0'~'9'（防止 stripNonDigits=false 時夾雜非數字字元）
        for (int i = 0; i < digits.length(); i++) {
            char ch = digits.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }

        // 步驟 5：依序將各位置數字乘上對應權重並累加為加權總和
        int sum = 0;
        for (int i = 0; i < spec.weights().length; i++) {
            sum += (digits.charAt(i) - '0') * spec.weights()[i];
        }
        // 計算總和除以模數之餘數，並取出字串最末碼作為比對對象
        int remainder = sum % spec.modulo();
        int lastDigit = digits.charAt(digits.length() - 1) - '0';

        // 步驟 6：依設定之檢核模式判定是否合法
        return switch (spec.mode()) {
            case MOD_EQUALS_ZERO -> remainder == 0;
            case REMAINDER_EQUALS_LAST -> remainder == lastDigit;
            case COMPLEMENT -> ((spec.modulo() - remainder) % spec.modulo()) == lastDigit;
            case COMPLEMENT_OR_ZERO_IF_GE_10 -> {
                // 例如日本 My Number（modulo=11）：餘數為 0 或 1 時補數 >= 10，依法規檢核碼定為 0
                int expected = remainder <= 1 ? 0 : (spec.modulo() - remainder);
                yield expected == lastDigit;
            }
        };
    }

    /**
     * 擷取原始字串中的所有 ASCII 數字字元（{@code 0-9}），自動略過空白、連字號與其他分隔符號。
     *
     * @param raw 原始候選字串
     * @return 僅含純數字字元之新字串
     */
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

    /**
     * 解析並驗證 {@code validatorConfig} JSON 參數，於規則寫入／熱重載期即完成 Fail-Fast 檢核與型別轉換。
     *
     * @param config 規則傳入之動態參數映射
     * @return 預解析完成之不可變內部規格 {@link ParsedSpec}
     * @throws IllegalArgumentException 當缺少必填參數、權重含負數、模數小於 2 或檢核模式未知時拋出
     */
    private static ParsedSpec parseSpec(Map<String, Object> config) {
        // 檢核 1：WEIGHTED_MODULO 必須提供 validatorConfig（至少含 weights 與 modulo）
        if (config == null) {
            throw new IllegalArgumentException("validatorConfig is required for WEIGHTED_MODULO validator");
        }
        // 檢核 2：解析並驗證權重陣列（不可為空且每個權重必須 >= 0，預轉為原始 int[] 提升執行期效能）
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
        // 檢核 3：模數至少須為 2（modulo <= 1 無法形成有效餘數檢核）
        int modulo = ValidatorConfigHelper.requireInt(config, KEY_MODULO);
        if (modulo < 2) {
            throw new IllegalArgumentException("validatorConfig.modulo must be >= 2");
        }
        // 檢核 4：解析檢核模式（省略時預設為 MOD_EQUALS_ZERO，大小寫不敏感）
        String modeStr = ValidatorConfigHelper.optionalString(config, KEY_CHECK_DIGIT_MODE, "MOD_EQUALS_ZERO")
                .toUpperCase(Locale.ROOT);
        CheckDigitMode mode;
        try {
            mode = CheckDigitMode.valueOf(modeStr);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported checkDigitMode: " + modeStr, ex);
        }
        // 檢核 5：是否於驗證前自動去除非數字分隔符（預設為 true）
        boolean stripNonDigits = ValidatorConfigHelper.optionalBoolean(config, KEY_STRIP_NON_DIGITS, true);
        return new ParsedSpec(weights, modulo, mode, stripNonDigits);
    }

    /**
     * 預解析完成之加權模數不可變執行規格（於規則編譯／熱重載時建立一次，供掃描期高速重複使用）。
     *
     * @param weights        各位數對應之非負整數權重陣列
     * @param modulo         模數（>= 2）
     * @param mode           餘數與最末碼之檢核比對模式
     * @param stripNonDigits 驗證前是否去除非數字分隔字元
     */
    private record ParsedSpec(int[] weights, int modulo, CheckDigitMode mode, boolean stripNonDigits) {
    }
}
