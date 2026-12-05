package com.dlp.infrastructure.engine.detection.pattern.catalog;

import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.pattern.Re2jPatternDetectionEngine;
import com.dlp.infrastructure.engine.detection.pattern.validator.BuiltInPatternValidatorStrategies;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.LuhnValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.NoneValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.strategy.ShannonEntropyValidatorStrategy;
import java.util.List;
import java.util.Map;

/**
 * 系統內建 12 條預設 L1 結構化機敏偵測規則目錄（Single Source of Truth）。
 * <p>
 * 集中維護台灣常見個資、企業統編、金融卡號與雲端開發憑證之預設規則定義，
 * 採開放式 {@code validatorType} 代碼與參數化 {@code validatorConfig}，
 * 同時供 {@link Re2jPatternDetectionEngine} 無參數建構子與 {@code DlpDefaultPatternRuleInitializer}
 * 啟動期冪等預載共用，確保程式碼與資料庫預設規則零落差。
 */
public final class BuiltInPatternRuleCatalog {

    /**
     * 單條內建規則預設定義。
     *
     * @param ruleId               固定可讀規則主鍵（如 {@code pattern-tw-national-id}）
     * @param ruleCode             唯一業務規則代碼
     * @param region               適用區域標籤（{@code TW}／{@code GLOBAL}）
     * @param category             規則群組分類（{@code PII}／{@code FINANCE}／{@code CLOUD_SECRET}／{@code INFRA}）
     * @param sensitivityType      歸屬之機敏資料大類
     * @param regexPattern         Google RE2/J 線性正則表達式
     * @param validatorType        第二段確定性演算法驗證器開放代碼
     * @param validatorConfig      驗證器動態參數設定（如 {@code {"minEntropy": 3.2}}）
     * @param baseScore            第一段基礎分數
     * @param validationBoostScore 第二段演算法校驗加分
     * @param contextBoostScore    第三段上下文關鍵字加分
     * @param contextKeywords      預設上下文關鍵字清單
     */
    public record BuiltInRuleDefinition(
            String ruleId,
            String ruleCode,
            String region,
            String category,
            SensitivityType sensitivityType,
            String regexPattern,
            String validatorType,
            Map<String, Object> validatorConfig,
            double baseScore,
            double validationBoostScore,
            double contextBoostScore,
            List<String> contextKeywords
    ) {
    }

    /**
     * 系統出廠預設之 12 條 L1 規則（5 條台灣在地規則 + 7 條全球通用規則）；
     * 啟動時由 {@code DlpDefaultPatternRuleInitializer} 冪等寫入 {@code dlp_pattern_rule}。
     */
    private static final List<BuiltInRuleDefinition> DEFAULT_RULES = List.of(
            // 1. 台灣國民身分證字號：英文字母 + 性別碼(1/2) + 8碼數字；無上下文 0.80 (MASK)、有上下文 1.00 (BLOCK)
            new BuiltInRuleDefinition(
                    "pattern-tw-national-id",
                    "TW_NATIONAL_ID",
                    "TW",
                    "PII",
                    SensitivityType.TW_NATIONAL_ID,
                    "(?i)\\b[A-Z][12]\\d{8}\\b",
                    BuiltInPatternValidatorStrategies.TW_NATIONAL_ID,
                    Map.of(),
                    0.40,
                    0.40,
                    0.20,
                    List.of("身分證", "身分證字號", "身份證", "國民身分證", "id", "national id", "roc id")
            ),
            // 2. 台灣新舊式居留證：第二碼為 8/9（新制）或 A-D（舊制）；無上下文 0.80、有上下文 1.00
            new BuiltInRuleDefinition(
                    "pattern-tw-resident-certificate",
                    "TW_RESIDENT_CERTIFICATE",
                    "TW",
                    "PII",
                    SensitivityType.TW_RESIDENT_CERTIFICATE,
                    "(?i)\\b[A-Z](?:[89]|[A-D])\\d{8}\\b",
                    BuiltInPatternValidatorStrategies.TW_RESIDENT_CERTIFICATE,
                    Map.of(),
                    0.40,
                    0.40,
                    0.20,
                    List.of("居留證", "統一證號", "外僑", "arc", "resident")
            ),
            // 3. 台灣公司統一編號（8碼）：無上下文 0.60 (AUDIT)，出現「統編／發票」才升至 0.95 (BLOCK)
            new BuiltInRuleDefinition(
                    "pattern-tw-unified-business-no",
                    "TW_UNIFIED_BUSINESS_NO",
                    "TW",
                    "FINANCE",
                    SensitivityType.TW_UNIFIED_BUSINESS_NO,
                    "\\b\\d{8}\\b",
                    BuiltInPatternValidatorStrategies.TW_UBN_2023,
                    Map.of(),
                    0.30,
                    0.30,
                    0.35,
                    List.of("統編", "統一編號", "營利事業", "發票", "tax id", "ubn", "gui")
            ),
            // 4. 台灣手機號碼：支援 +886 / 09xx 與連字號／空白分隔；無上下文 0.70、有上下文 0.95
            new BuiltInRuleDefinition(
                    "pattern-tw-mobile-phone",
                    "TW_MOBILE_PHONE",
                    "TW",
                    "PII",
                    SensitivityType.TW_MOBILE_PHONE,
                    "(?:\\+?886[- ]?9\\d{2}[- ]?\\d{3}[- ]?\\d{3}|\\b09\\d{2}[- ]?\\d{3}[- ]?\\d{3}\\b)",
                    NoneValidatorStrategy.CODE,
                    Map.of(),
                    0.50,
                    0.20,
                    0.25,
                    List.of("手機", "行動電話", "電話", "聯絡", "mobile", "phone", "tel")
            ),
            // 5. 台灣市話號碼：區碼 02–08 搭配分隔符號與 7–8 碼號碼；無上下文 0.55、有上下文 0.85
            new BuiltInRuleDefinition(
                    "pattern-tw-landline-phone",
                    "TW_LANDLINE_PHONE",
                    "TW",
                    "PII",
                    SensitivityType.TW_LANDLINE_PHONE,
                    "\\b0[2-8][- )]\\d{3,4}[- ]?\\d{4}\\b",
                    NoneValidatorStrategy.CODE,
                    Map.of(),
                    0.40,
                    0.15,
                    0.30,
                    List.of("市話", "電話", "分機", "公司電話", "tel", "phone")
            ),
            // 6. 信用卡號：支援 4-4-4-4、Amex 4-6-5 與連續 13–16 碼 + Luhn 校驗；無上下文 0.80、有上下文 1.00
            new BuiltInRuleDefinition(
                    "pattern-global-credit-card",
                    "GLOBAL_CREDIT_CARD",
                    "GLOBAL",
                    "FINANCE",
                    SensitivityType.CREDIT_CARD,
                    "\\b(?:\\d{4}[- ]?\\d{4}[- ]?\\d{4}[- ]?\\d{4}|\\d{4}[- ]?\\d{6}[- ]?\\d{5}|\\d{13,16})\\b",
                    LuhnValidatorStrategy.CODE,
                    Map.of(),
                    0.40,
                    0.40,
                    0.20,
                    List.of("信用卡", "卡號", "刷卡", "visa", "mastercard", "jcb", "credit card", "card")
            ),
            // 7. 電子郵件地址：標準 Email 格式；無上下文 0.70、有上下文 0.90
            new BuiltInRuleDefinition(
                    "pattern-global-email",
                    "GLOBAL_EMAIL",
                    "GLOBAL",
                    "PII",
                    SensitivityType.EMAIL,
                    "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b",
                    NoneValidatorStrategy.CODE,
                    Map.of(),
                    0.55,
                    0.15,
                    0.20,
                    List.of("信箱", "電郵", "電子郵件", "email", "e-mail", "mail")
            ),
            // 8. 內部私有 IPv4：限 RFC 1918 與 127/8，公網 IP 直接排除；無上下文 0.60、有上下文 0.85
            new BuiltInRuleDefinition(
                    "pattern-global-internal-ip",
                    "GLOBAL_INTERNAL_IP",
                    "GLOBAL",
                    "INFRA",
                    SensitivityType.INTERNAL_IP,
                    "\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b",
                    BuiltInPatternValidatorStrategies.PRIVATE_IPV4,
                    Map.of(),
                    0.35,
                    0.25,
                    0.25,
                    List.of("內網", "伺服器", "主機", "位址", "ip", "host", "server", "internal")
            ),
            // 9. 雲端／AI 服務 API Key：AWS(AKIA)、Google(AIza)、GitHub(ghp_)、OpenAI(sk-) + 資訊熵 >= 3.2；無上下文即 0.90
            new BuiltInRuleDefinition(
                    "pattern-cloud-default-api-key",
                    "CLOUD_DEFAULT_API_KEY",
                    "GLOBAL",
                    "CLOUD_SECRET",
                    SensitivityType.API_KEY,
                    "(?:AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{35}|ghp_[0-9A-Za-z]{36}|sk-[A-Za-z0-9_-]{20,})",
                    ShannonEntropyValidatorStrategy.CODE,
                    Map.of(ShannonEntropyValidatorStrategy.KEY_MIN_ENTROPY, 3.2),
                    0.50,
                    0.40,
                    0.10,
                    List.of("api", "key", "token", "secret", "金鑰", "密鑰", "憑證")
            ),
            // 10. JWT 權杖：三段 Base64URL + 資訊熵 >= 3.5；無上下文即 0.90
            new BuiltInRuleDefinition(
                    "pattern-global-jwt-token",
                    "GLOBAL_JWT_TOKEN",
                    "GLOBAL",
                    "CLOUD_SECRET",
                    SensitivityType.JWT_TOKEN,
                    "\\beyJ[A-Za-z0-9_-]{10,}\\.eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\b",
                    ShannonEntropyValidatorStrategy.CODE,
                    Map.of(ShannonEntropyValidatorStrategy.KEY_MIN_ENTROPY, 3.5),
                    0.55,
                    0.35,
                    0.10,
                    List.of("jwt", "bearer", "authorization", "token", "權杖")
            ),
            // 11. PEM 格式私鑰標頭：一旦命中即視為極高風險 (1.00)
            new BuiltInRuleDefinition(
                    "pattern-global-private-key",
                    "GLOBAL_PRIVATE_KEY",
                    "GLOBAL",
                    "CLOUD_SECRET",
                    SensitivityType.PRIVATE_KEY,
                    "-----BEGIN (?:RSA |EC |DSA |OPENSSH |ENCRYPTED )?PRIVATE KEY-----",
                    NoneValidatorStrategy.CODE,
                    Map.of(),
                    0.95,
                    0.05,
                    0.0,
                    List.of("private key", "私鑰", "pem")
            ),
            // 12. 資料庫或服務連線字串：JDBC URL 或含帳密之資料庫／訊息佇列 URI；無上下文 0.85、有上下文 1.00
            new BuiltInRuleDefinition(
                    "pattern-global-connection-string",
                    "GLOBAL_CONNECTION_STRING",
                    "GLOBAL",
                    "INFRA",
                    SensitivityType.CONNECTION_STRING,
                    "(?i)(?:jdbc:(?:postgresql|mysql|mariadb|oracle|sqlserver|h2):[^\\s\"']+|(?:mongodb(?:\\+srv)?|postgres(?:ql)?|mysql|redis|amqp)://[^\\s\"':]+:[^\\s\"'@]+@[^\\s\"']+)",
                    NoneValidatorStrategy.CODE,
                    Map.of(),
                    0.55,
                    0.30,
                    0.15,
                    List.of("datasource", "jdbc", "connection", "連線字串", "資料庫", "password")
            )
    );

    private BuiltInPatternRuleCatalog() {
    }

    /**
     * 取得系統內建 12 條預設規則之不可變清單。
     *
     * @return 內建預設規則定義清單
     */
    public static List<BuiltInRuleDefinition> defaults() {
        return DEFAULT_RULES;
    }
}
