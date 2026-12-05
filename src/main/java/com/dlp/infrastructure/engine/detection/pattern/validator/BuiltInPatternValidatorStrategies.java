package com.dlp.infrastructure.engine.detection.pattern.validator;

import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.CidrMatchValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.LuhnValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.Mod97IbanValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.NoneValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.ShannonEntropyValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.WeightedModuloValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.support.PatternChecksumValidators;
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

    /** 內建代碼：台灣國民身分證字號檢核器 */
    public static final String TW_NATIONAL_ID = "TW_NATIONAL_ID";

    /** 內建代碼：台灣新／舊式外僑居留證檢核器 */
    public static final String TW_RESIDENT_CERTIFICATE = "TW_RESIDENT_CERTIFICATE";

    /** 內建代碼：台灣財政部 2023 新制 8 碼統一編號檢核器 */
    public static final String TW_UBN_2023 = "TW_UBN_2023";

    /** 內建代碼：RFC 1918 與 127/8 私有 IPv4 網段檢核器 */
    public static final String PRIVATE_IPV4 = "PRIVATE_IPV4";

    private BuiltInPatternValidatorStrategies() {
    }

    /**
     * 取得全部 10 組系統內建驗證器策略（6 組參數化通用引擎 + 4 組無參數固定演算法）。
     *
     * @return 內建驗證器策略不可變清單
     */
    public static List<PatternValidatorStrategy> all() {
        return List.of(
                // 參數化通用驗證器（Function Configurable）
                new NoneValidatorStrategy(),
                new ShannonEntropyValidatorStrategy(),
                new WeightedModuloValidatorStrategy(),
                new Mod97IbanValidatorStrategy(),
                new CidrMatchValidatorStrategy(),
                new LuhnValidatorStrategy(),
                // 台灣在地與 RFC 1918 標準檢核器
                new FixedValidatorStrategy(
                        TW_NATIONAL_ID,
                        "台灣國民身分證字號官方縣市碼與加權檢核碼驗證",
                        PatternChecksumValidators::isValidTaiwanNationalId
                ),
                new FixedValidatorStrategy(
                        TW_RESIDENT_CERTIFICATE,
                        "台灣新／舊式外僑居留證統一證號加權檢核碼驗證",
                        PatternChecksumValidators::isValidTaiwanResidentCertificate
                ),
                new FixedValidatorStrategy(
                        TW_UBN_2023,
                        "台灣財政部 2023 新制 8 碼公司統一編號乘數檢核驗證",
                        PatternChecksumValidators::isValidTaiwanUnifiedBusinessNo
                ),
                new FixedValidatorStrategy(
                        PRIVATE_IPV4,
                        "RFC 1918 私有網段（10/8、172.16/12、192.168/16）與 127/8 迴路網段驗證",
                        PatternChecksumValidators::isValidPrivateIpv4
                )
        );
    }

    /**
     * 無額外設定參數之固定演算法驗證器記錄實作。
     *
     * @param code        驗證器唯一代碼
     * @param description 驗證器業務與演算法說明
     * @param predicate   底層確定性檢核函式
     */
    private record FixedValidatorStrategy(
            String code,
            String description,
            Predicate<String> predicate
    ) implements PatternValidatorStrategy {

        @Override
        public Predicate<String> create(Map<String, Object> config) {
            return predicate;
        }
    }
}
