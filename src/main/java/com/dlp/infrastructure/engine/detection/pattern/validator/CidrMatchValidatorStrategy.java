package com.dlp.infrastructure.engine.detection.pattern.validator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 參數化 IPv4 CIDR 網段比對策略（{@code CIDR_MATCH}）。
 * <p>
 * 支援維運人員透過 {@code validatorConfig.cidrs} 自訂任意企業內網／雲端 VPC／CGNAT 網段
 * （如 {@code ["10.0.0.0/8", "100.64.0.0/10"]}），建構期預先解析位元遮罩，執行期以 $O(1)$ 位元運算比對。
 */
public final class CidrMatchValidatorStrategy implements PatternValidatorStrategy {

    public static final String CODE = "CIDR_MATCH";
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

    private static boolean matchesAny(String raw, List<CidrRange> ranges) {
        Long ip = parseIpv4(raw);
        if (ip == null) {
            return false;
        }
        int ipInt = ip.intValue();
        for (CidrRange range : ranges) {
            if ((ipInt & range.mask()) == range.network()) {
                return true;
            }
        }
        return false;
    }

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
            int mask = prefix == 0 ? 0 : (int) (0xFFFFFFFFL << (32 - prefix));
            int network = ip.intValue() & mask;
            ranges.add(new CidrRange(network, mask));
        }
        return List.copyOf(ranges);
    }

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

    private record CidrRange(int network, int mask) {
    }
}
