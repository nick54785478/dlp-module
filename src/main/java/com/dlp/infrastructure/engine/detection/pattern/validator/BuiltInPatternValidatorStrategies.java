package com.dlp.infrastructure.engine.detection.pattern.validator;

import com.dlp.infrastructure.engine.detection.pattern.PatternChecksumValidators;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 系統內建之開放式驗證器策略集合（Pure Java Factory）。
 * <p>
 * 涵蓋 6 組「參數化通用驗證器」（免改碼支援跨國檢核碼、IBAN、CIDR 與多雲金鑰）與
 * 4 組「台灣與標準內網專用驗證器」，由 {@code DlpEngineConfig} 載入至 {@code PatternValidatorRegistry}，
 * 並允許宿主專案透過實作 {@link PatternValidatorStrategy} Bean 自由新增或覆寫自訂策略。
 */
public final class BuiltInPatternValidatorStrategies {

    public static final String TW_NATIONAL_ID = "TW_NATIONAL_ID";
    public static final String TW_RESIDENT_CERTIFICATE = "TW_RESIDENT_CERTIFICATE";
    public static final String TW_UBN_2023 = "TW_UBN_2023";
    public static final String PRIVATE_IPV4 = "PRIVATE_IPV4";

    private BuiltInPatternValidatorStrategies() {
    }

    /**
     * 取得全部 10 組系統內建驗證器策略。
     *
     * @return 內建驗證器策略清單
     */
    public static List<PatternValidatorStrategy> all() {
        return List.of(
                new NoneValidatorStrategy(),
                new ShannonEntropyValidatorStrategy(),
                new WeightedModuloValidatorStrategy(),
                new Mod97IbanValidatorStrategy(),
                new CidrMatchValidatorStrategy(),
                new LuhnValidatorStrategy(),
                fixedStrategy(
                        TW_NATIONAL_ID,
                        "台灣國民身分證字號官方縣市碼與加權檢核碼驗證",
                        PatternChecksumValidators::isValidTaiwanNationalId
                ),
                fixedStrategy(
                        TW_RESIDENT_CERTIFICATE,
                        "台灣新／舊式外僑居留證統一證號加權檢核碼驗證",
                        PatternChecksumValidators::isValidTaiwanResidentCertificate
                ),
                fixedStrategy(
                        TW_UBN_2023,
                        "台灣財政部 2023 新制 8 碼公司統一編號乘數檢核驗證",
                        PatternChecksumValidators::isValidTaiwanUnifiedBusinessNo
                ),
                fixedStrategy(
                        PRIVATE_IPV4,
                        "RFC 1918 私有網段（10/8、172.16/12、192.168/16）與 127/8 迴路網段驗證",
                        PatternChecksumValidators::isValidPrivateIpv4
                )
        );
    }

    private static PatternValidatorStrategy fixedStrategy(
            String code,
            String description,
            Predicate<String> predicate
    ) {
        return new PatternValidatorStrategy() {
            @Override
            public String code() {
                return code;
            }

            @Override
            public String description() {
                return description;
            }

            @Override
            public Predicate<String> create(Map<String, Object> config) {
                return predicate;
            }
        };
    }
}
