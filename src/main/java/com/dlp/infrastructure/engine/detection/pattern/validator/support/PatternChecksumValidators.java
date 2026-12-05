package com.dlp.infrastructure.engine.detection.pattern.validator.support;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * L1 結構化機敏資料確定性演算法驗證器與資訊熵計算工具。
 * <p>
 * 封裝台灣國民身分證字號、新舊式居留證、財政部 2023 新制公司統一編號、
 * 信用卡 Luhn 演算法、私有 IPv4 網段檢查與 Shannon Entropy 資訊熵計算，
 * 作為三段式防誤報機制的第二道演算法校驗防線；驗證不通過之候選字串會直接被偵測引擎淘汰。
 */
public final class PatternChecksumValidators {

    /**
     * 台灣身分證與居留證首碼英文字母對應之兩位縣市數值表（A=10, ..., O=35）
     */
    private static final Map<Character, Integer> TW_AREA_CODES = createTaiwanAreaCodes();

    /**
     * 台灣身分證與居留證 11 位展開數值之官方加權乘數
     */
    private static final int[] TW_ID_WEIGHTS = {1, 9, 8, 7, 6, 5, 4, 3, 2, 1, 1};

    /**
     * 台灣 8 碼公司統一編號之財政部邏輯乘數
     */
    private static final int[] TW_UBN_WEIGHTS = {1, 2, 1, 2, 1, 2, 4, 1};

    private PatternChecksumValidators() {
    }

    /**
     * 驗證台灣國民身分證字號（1 碼英文字母 + 性別碼 1/2 + 8 碼數字 + 官方加權檢核碼）。
     *
     * @param raw 候選字串
     * @return {@code true} 表示通過格式與檢核碼驗證
     */
    public static boolean isValidTaiwanNationalId(String raw) {
        if (raw == null || raw.length() != 10) {
            return false;
        }
        String upper = raw.toUpperCase(Locale.ROOT);
        Integer areaCode = TW_AREA_CODES.get(upper.charAt(0));
        char gender = upper.charAt(1);
        // 第二碼必須為男性(1)或女性(2)
        if (areaCode == null || (gender != '1' && gender != '2')) {
            return false;
        }
        return verifyTaiwanTenCharChecksum(areaCode, gender - '0', upper);
    }

    /**
     * 驗證台灣新式（第二碼 8/9）與舊式（第二碼 A–D）外來人口統一證號／居留證。
     *
     * @param raw 候選字串
     * @return {@code true} 表示通過格式與檢核碼驗證
     */
    public static boolean isValidTaiwanResidentCertificate(String raw) {
        if (raw == null || raw.length() != 10) {
            return false;
        }
        String upper = raw.toUpperCase(Locale.ROOT);
        Integer areaCode = TW_AREA_CODES.get(upper.charAt(0));
        if (areaCode == null) {
            return false;
        }
        char second = upper.charAt(1);
        int secondDigit;
        if (second == '8' || second == '9') {
            // 新式居留證：第二碼 8(男) 或 9(女)，直接以數值參與加權
            secondDigit = second - '0';
        } else if (second >= 'A' && second <= 'D') {
            // 舊式居留證：第二碼為 A–D，取對應縣市代碼之個位數參與加權
            Integer secondArea = TW_AREA_CODES.get(second);
            if (secondArea == null) {
                return false;
            }
            secondDigit = secondArea % 10;
        } else {
            return false;
        }
        return verifyTaiwanTenCharChecksum(areaCode, secondDigit, upper);
    }

    /**
     * 驗證台灣 8 碼公司統一編號（依財政部 2023 年新制邏輯檢核規則）。
     * <p>
     * 將 8 碼數字分別乘以權重 {@code [1, 2, 1, 2, 1, 2, 4, 1]}，再將每項乘積的十位數與個位數相加求和；
     * 若總和可被 {@code 5} 整除，或第 7 碼為 {@code 7} 且「總和 + 1」可被 {@code 5} 整除即為合法。
     *
     * @param raw 候選 8 碼數字字串
     * @return {@code true} 表示通過統一編號檢核
     */
    public static boolean isValidTaiwanUnifiedBusinessNo(String raw) {
        if (raw == null || raw.length() != 8) {
            return false;
        }
        int sum = 0;
        boolean allZero = true;
        for (int i = 0; i < 8; i++) {
            char ch = raw.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
            int digit = ch - '0';
            if (digit != 0) {
                allZero = false;
            }
            int product = digit * TW_UBN_WEIGHTS[i];
            // 乘積大於 9 時拆成十位數與個位數相加（例如 16 -> 1 + 6 = 7）
            sum += (product / 10) + (product % 10);
        }
        // 排除無效的全 0 編號 "00000000"
        if (allZero) {
            return false;
        }
        if (sum % 5 == 0) {
            return true;
        }
        // 第 7 碼為 7 時（7 * 4 = 28 -> 2 + 8 = 10 -> 1 + 0 = 1），依財政部規則允許總和 + 1 整除 5
        return raw.charAt(6) == '7' && (sum + 1) % 5 == 0;
    }

    /**
     * 驗證信用卡號（移除空白與連字號後檢核長度 13–19 碼、排除全同數字並執行 Luhn 演算法）。
     *
     * @param raw 候選信用卡號字串
     * @return {@code true} 表示通過 Luhn 校驗
     */
    public static boolean isValidCreditCardLuhn(String raw) {
        if (raw == null) {
            return false;
        }
        String digits = raw.replaceAll("[-\\s]", "");
        if (digits.length() < 13 || digits.length() > 19) {
            return false;
        }
        boolean allSame = true;
        char first = digits.charAt(0);
        int sum = 0;
        boolean doubleDigit = false;
        // 由最右側校驗碼向左逐位掃描，每逢偶數位乘以 2（超過 9 減 9）
        for (int i = digits.length() - 1; i >= 0; i--) {
            char ch = digits.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
            if (ch != first) {
                allSame = false;
            }
            int d = ch - '0';
            if (doubleDigit) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleDigit = !doubleDigit;
        }
        // 排除全同假卡號（如 0000000000000000）並驗證 Luhn 總和能被 10 整除
        return !allSame && sum % 10 == 0;
    }

    /**
     * 驗證字串是否為合法的內部私有 IPv4 位址（RFC 1918：10/8、172.16/12、192.168/16 或本機 127/8）。
     *
     * @param raw 候選 IPv4 字串
     * @return {@code true} 表示為合法內部私有網段 IPv4；公開網際網路 IP 回傳 {@code false}
     */
    public static boolean isValidPrivateIpv4(String raw) {
        if (raw == null) {
            return false;
        }
        String[] parts = raw.split("\\.");
        if (parts.length != 4) {
            return false;
        }
        int[] octets = new int[4];
        for (int i = 0; i < 4; i++) {
            if (parts[i].isEmpty() || parts[i].length() > 3) {
                return false;
            }
            int val;
            try {
                val = Integer.parseInt(parts[i]);
            } catch (NumberFormatException ex) {
                return false;
            }
            if (val < 0 || val > 255) {
                return false;
            }
            octets[i] = val;
        }
        int first = octets[0];
        int second = octets[1];
        // 僅放行私有網段與本機迴路，自動過濾 8.8.8.8 等公網 IP
        return first == 10
            || (first == 172 && second >= 16 && second <= 31)
            || (first == 192 && second == 168)
            || first == 127;
    }

    /**
     * 計算字串的 Shannon Entropy（香農資訊熵，單位：bits/char），用於判別高隨機度憑證與密鑰。
     * <p>
     * 計算公式：{@code H = -sum(p_i * log2(p_i))}。重複字元極多之假金鑰（如 {@code sk-aaaaaaaa...}）
     * 熵值極低，可藉此濾除開發文件中的範例假憑證。
     *
     * @param value 待測字串
     * @return 資訊熵數值（空字串回傳 0.0）
     */
    public static double shannonEntropy(String value) {
        if (value == null || value.isEmpty()) {
            return 0.0;
        }
        Map<Character, Integer> frequencies = new HashMap<>();
        for (int i = 0; i < value.length(); i++) {
            frequencies.merge(value.charAt(i), 1, Integer::sum);
        }
        double entropy = 0.0;
        double length = value.length();
        for (int count : frequencies.values()) {
            double probability = count / length;
            entropy -= probability * (Math.log(probability) / Math.log(2.0));
        }
        return entropy;
    }

    /**
     * 共用之台灣 10 碼證號加權檢核計算：將首碼兩位縣市數值、第二碼數值與後 8 碼展開為 11 位後加權求和。
     *
     * @param areaCode    首碼對應之兩位縣市數值（10–35）
     * @param secondDigit 第二碼轉換後的單一數字（0–9）
     * @param upper       轉大寫後之 10 碼完整證號
     * @return {@code true} 表示加權總和可被 10 整除
     */
    private static boolean verifyTaiwanTenCharChecksum(int areaCode, int secondDigit, String upper) {
        int[] digits = new int[11];
        digits[0] = areaCode / 10;
        digits[1] = areaCode % 10;
        digits[2] = secondDigit;
        for (int i = 2; i < 10; i++) {
            char ch = upper.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
            digits[i + 1] = ch - '0';
        }
        int sum = 0;
        for (int i = 0; i < 11; i++) {
            sum += digits[i] * TW_ID_WEIGHTS[i];
        }
        return sum % 10 == 0;
    }

    /**
     * 建立台灣身分證與居留證首碼英文字母之官方數值對照表（注意 I=34、O=35、W=32、Z=33 特殊排序）。
     *
     * @return 不可變之字母與縣市代碼對照表
     */
    private static Map<Character, Integer> createTaiwanAreaCodes() {
        Map<Character, Integer> codes = new HashMap<>();
        String letters = "ABCDEFGHJKLMNPQRSTUVXYWZIO";
        int[] values = {
            10, 11, 12, 13, 14, 15, 16, 17, 18, 19,
            20, 21, 22, 23, 24, 25, 26, 27, 28, 29,
            30, 31, 32, 33, 34, 35
        };
        for (int i = 0; i < letters.length(); i++) {
            codes.put(letters.charAt(i), values[i]);
        }
        return Map.copyOf(codes);
    }
}
