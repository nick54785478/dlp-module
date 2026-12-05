package com.dlp.infrastructure.engine.detection.pattern.validator.strategy;

import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.support.ValidatorConfigHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 參數化 IPv4 CIDR 網段比對策略（{@code CIDR_MATCH}）。
 * <p>
 * 支援維運人員透過 {@code validatorConfig.cidrs} 自訂任意企業內網／雲端 VPC／CGNAT 網段
 * （如 {@code ["10.0.0.0/8", "100.64.0.0/10"]}），於規則編譯期預先解析 32 位元網路遮罩，
 * 掃描期僅以 O(1) 位元運算判定候選 IPv4 是否落於目標網段內。
 */
public final class CidrMatchValidatorStrategy implements PatternValidatorStrategy {

    /** 驗證器開放代碼 */
    public static final String CODE = "CIDR_MATCH";

    /** 設定參數鍵：CIDR 網段清單 */
    public static final String KEY_CIDRS = "cidrs";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String description() {
        return "參數化 IPv4 CIDR 網段比對器：透過 JSON 自訂內網、VPC 或專線網段清單";
    }

    @Override
    public Map<String, String> configSchema() {
        return Map.of(KEY_CIDRS, "string[] (required), e.g. [\"10.0.0.0/8\", \"100.64.0.0/10\"]");
    }

    @Override
    public void validateConfig(Map<String, Object> config) {
        parseCidrs(config);
    }

    @Override
    public Predicate<String> create(Map<String, Object> config) {
        List<CidrRange> ranges = parseCidrs(config);
        return value -> matchesAny(value, ranges);
    }

    /**
     * 檢查候選 IPv4 字串是否落於任一預先解析之 CIDR 網段內。
     *
     * @param raw    候選 IPv4 字串
     * @param ranges 預先解析完成之 CIDR 網段清單
     * @return {@code true} 表示合法 IPv4 且命中任一目標網段
     */
    private static boolean matchesAny(String raw, List<CidrRange> ranges) {
        Long ip = parseIpv4(raw);
        if (ip == null) {
            return false;
        }
        int ipInt = ip.intValue();
        for (CidrRange range : ranges) {
            // 將候選 IP 套用子網遮罩後，若等於網路位址即落於該 CIDR 網段內
            if ((ipInt & range.mask()) == range.network()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 解析並驗證 {@code validatorConfig.cidrs} 內所有 CIDR 表示法。
     */
    private static List<CidrRange> parseCidrs(Map<String, Object> config) {
        if (config == null) {
            throw new IllegalArgumentException("validatorConfig.cidrs is required for CIDR_MATCH validator");
        }
        List<String> cidrStrings = ValidatorConfigHelper.optionalStringList(config, KEY_CIDRS);
        if (cidrStrings.isEmpty()) {
            throw new IllegalArgumentException("validatorConfig.cidrs must not be empty");
        }
        List<CidrRange> ranges = new ArrayList<>(cidrStrings.size());
        for (String cidr : cidrStrings) {
            ranges.add(parseSingleCidr(cidr));
        }
        return List.copyOf(ranges);
    }

    /**
     * 解析單筆 CIDR 字串（如 {@code 100.64.0.0/10}）為 32 位元網路位址與子網遮罩。
     */
    private static CidrRange parseSingleCidr(String cidr) {
        String[] parts = cidr.trim().split("/");
        if (parts.length != 2) {
            throw new IllegalArgumentException("Invalid CIDR notation: " + cidr);
        }
        Long ip = parseIpv4(parts[0]);
        if (ip == null) {
            throw new IllegalArgumentException("Invalid IPv4 address in CIDR: " + cidr);
        }
        int prefix;
        try {
            prefix = Integer.parseInt(parts[1]);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid CIDR prefix length: " + cidr, ex);
        }
        if (prefix < 0 || prefix > 32) {
            throw new IllegalArgumentException("CIDR prefix must be between 0 and 32: " + cidr);
        }
        // prefix=0 時遮罩為 0（全網段）；其餘將 32 個 1 位元左移 (32 - prefix) 產生子網遮罩
        int mask = prefix == 0 ? 0 : (int) (0xFFFFFFFFL << (32 - prefix));
        int network = ip.intValue() & mask;
        return new CidrRange(network, mask);
    }

    /**
     * 將點分十進位 IPv4 字串解析為無號 32 位元整數（以 {@code Long} 承載）；格式或範圍不合法時回傳 {@code null}。
     */
    private static Long parseIpv4(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] octets = raw.trim().split("\\.");
        if (octets.length != 4) {
            return null;
        }
        long result = 0L;
        for (String octet : octets) {
            if (octet.isEmpty() || octet.length() > 3) {
                return null;
            }
            int val;
            try {
                val = Integer.parseInt(octet);
            } catch (NumberFormatException ex) {
                return null;
            }
            if (val < 0 || val > 255) {
                return null;
            }
            result = (result << 8) | val;
        }
        return result;
    }

    /**
     * 預先計算完成之單一 IPv4 CIDR 位元遮罩範圍。
     *
     * @param network 經遮罩對齊後之 32 位元網路位址
     * @param mask    32 位元子網遮罩
     */
    private record CidrRange(int network, int mask) {
    }
}
