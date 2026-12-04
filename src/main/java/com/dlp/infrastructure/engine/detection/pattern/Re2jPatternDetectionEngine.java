package com.dlp.infrastructure.engine.detection.pattern;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.google.re2j.Matcher;
import com.google.re2j.Pattern;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * L1 結構化機敏資料偵測引擎（Google RE2/J + 演算法校驗 + 上下文視窗加權）。
 * <p>
 * 本類別是實際執行「機敏資料偵測」的核心引擎：
 * <ol>
 *   <li>建構時預先編譯全部 12 類結構化機敏規則（使用 Google RE2/J 線性自動機，徹底杜絕 ReDoS 回溯風險）。</li>
 *   <li>掃描時僅依據策略傳入之 {@code enabledTypes} 開關清單，從規則表取出對應規則逐一比對。</li>
 *   <li>每筆候選命中依序通過：格式初篩 → 演算法校驗（失敗即淘汰）→ 上下文視窗加權 → 產生去敏證據片段。</li>
 * </ol>
 */
@Component
public class Re2jPatternDetectionEngine {

    /**
     * 本偵測器識別名稱（寫入命中明細便於日後誤報歸因）
     */
    public static final String DETECTOR_NAME = "pattern-re2j";

    /**
     * 上下文視窗掃描半徑：往命中起點之前與終點之後各取 32 個字元
     */
    private static final int CONTEXT_WINDOW_RADIUS = 32;

    /**
     * API Key 判定為高隨機度真實金鑰的最低 Shannon Entropy 門檻（bits/char）
     */
    private static final double MIN_API_KEY_ENTROPY = 3.2;

    /**
     * JWT Token 判定為真實憑證的最低 Shannon Entropy 門檻（bits/char）
     */
    private static final double MIN_JWT_ENTROPY = 3.5;

    /**
     * 去敏遮罩引擎（供產出不含明文之 {@code maskedSnippet} 使用）
     */
    private final DataMaskingEngine dataMaskingEngine;

    /**
     * 以機敏分類為鍵的預編譯規則查找表（於建構時初始化為不可變 Map）
     */
    private final Map<SensitivityType, PatternRuleSpec> ruleRegistry;

    /**
     * 建立並預編譯所有 L1 結構化機敏偵測規則。
     *
     * @param dataMaskingEngine 去敏遮罩引擎（用於產出安全之 {@code maskedSnippet}）
     */
    public Re2jPatternDetectionEngine(DataMaskingEngine dataMaskingEngine) {
        this.dataMaskingEngine = Objects.requireNonNull(dataMaskingEngine, "dataMaskingEngine must not be null");
        this.ruleRegistry = buildDefaultRules();
    }

    /**
     * 依策略啟用的機敏資料分類清單執行 L1 結構化規則掃描。
     * <p>
     * 僅會執行 {@code enabledTypes} 中有勾選且存在於 {@link #ruleRegistry} 的規則；
     * 未勾選的分類將直接略過不掃描。
     *
     * @param content      待掃描純文字內容
     * @param enabledTypes 策略啟用偵測的機敏資料分類集合（開關清單）
     * @return 所有通過演算法校驗之命中明細清單（每筆皆已附帶綜合信心分數與去敏證據片段）
     */
    public List<DetectionFindingGottenResult> scan(String content, Set<SensitivityType> enabledTypes) {
        if (content == null || content.isEmpty() || enabledTypes == null || enabledTypes.isEmpty()) {
            return List.of();
        }
        // 預先轉小寫一份，供所有規則的上下文視窗比對重複使用，避免迴圈內反覆配置字串
        String lowerContent = content.toLowerCase(Locale.ROOT);
        List<DetectionFindingGottenResult> findings = new ArrayList<>();

        // 依策略勾選的分類逐一查表執行對應偵測規則
        for (SensitivityType type : enabledTypes) {
            PatternRuleSpec spec = ruleRegistry.get(type);
            if (spec == null) {
                // 非結構化規則類型（如 CUSTOM_KEYWORD、PERSON_NAME）交由其他偵測引擎處理，此處略過
                continue;
            }

            // 第一段（格式初篩）：以預編譯 RE2/J 線性正則找出所有候選區間 [start, end)
            Matcher matcher = spec.compiledPattern().matcher(content);
            while (matcher.find()) {
                int start = matcher.start();
                int end = matcher.end();
                String matchedText = content.substring(start, end);

                // 第二段（確定性演算法校驗）：檢核碼／Luhn／私有網段／資訊熵不通過者直接淘汰，防止假陽性誤報
                boolean validationPassed = true;
                if (spec.validator() != null) {
                    validationPassed = spec.validator().test(matchedText);
                    if (!validationPassed) {
                        continue;
                    }
                }

                // 第三段（上下文視窗加權）：檢查命中位置前後各 32 字元是否出現關聯語境關鍵字
                boolean contextMatched = hasContextKeyword(lowerContent, start, end, spec.contextKeywords());

                // 彙整三段分數（上限 1.0），並當場將原始明文去敏為安全證據片段
                double totalScore = calculateScore(spec, validationPassed, contextMatched);
                String maskedSnippet = buildMaskedSnippet(spec.sensitivityType(), matchedText);

                findings.add(new DetectionFindingGottenResult(
                    spec.sensitivityType(),
                    new TextSpan(start, end),
                    new ConfidenceScore(totalScore),
                    DETECTOR_NAME,
                    maskedSnippet
                ));
            }
        }
        return findings;
    }

    /**
     * 依三段式評分公式計算單筆命中的綜合信心分數（取小數點後三位，上限封頂 1.0）。
     *
     * @param spec             規則規格（含基礎分、校驗加分與上下文加分）
     * @param validationPassed 第二段演算法校驗是否通過
     * @param contextMatched   第三段上下文視窗是否命中任一關聯詞
     * @return 綜合信心分數（0.0 ~ 1.0）
     */
    private double calculateScore(PatternRuleSpec spec, boolean validationPassed, boolean contextMatched) {
        double score = spec.baseScore();
        if (validationPassed) {
            score += spec.validationBoostScore();
        }
        if (contextMatched) {
            score += spec.contextBoostScore();
        }
        // 以四捨五入消除浮點數二進位誤差（如 0.4 + 0.4 + 0.2 = 1.0000000000000002）並封頂於 1.0
        return Math.min(1.0, Math.round(score * 1000.0) / 1000.0);
    }

    /**
     * 檢查命中區間前後 {@value #CONTEXT_WINDOW_RADIUS} 字元內是否出現任一上下文關聯關鍵字。
     *
     * @param lowerContent 已轉小寫的完整待檢文本
     * @param start        命中起始索引（含）
     * @param end          命中結束索引（不含）
     * @param keywords     該分類對應之上下文關鍵字清單
     * @return {@code true} 表示周邊語境命中關鍵字
     */
    private boolean hasContextKeyword(String lowerContent, int start, int end, List<String> keywords) {
        if (keywords == null || keywords.isEmpty()) {
            return false;
        }
        int windowStart = Math.max(0, start - CONTEXT_WINDOW_RADIUS);
        int windowEnd = Math.min(lowerContent.length(), end + CONTEXT_WINDOW_RADIUS);
        String window = lowerContent.substring(windowStart, windowEnd);
        for (String keyword : keywords) {
            if (window.contains(keyword.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 將單筆命中原文即時轉為不可逆去敏證據片段，確保應用層 DTO 與稽核表不留存明文。
     * <p>
     * 私鑰與資料庫連線字串風險極高，一律採全遮蔽（{@code FULL_REDACT}）；其餘類型採部分遮罩（{@code PARTIAL_MASK}）。
     *
     * @param type        命中的機敏資料分類
     * @param matchedText 命中的原始字串片段
     * @return 格式為 {@code "<分類代碼>:<去敏片段>"} 的安全證據字串
     */
    private String buildMaskedSnippet(SensitivityType type, String matchedText) {
        MaskingMode mode = (type == SensitivityType.PRIVATE_KEY || type == SensitivityType.CONNECTION_STRING)
            ? MaskingMode.FULL_REDACT
            : MaskingMode.PARTIAL_MASK;
        return type.name() + ":" + dataMaskingEngine.maskSegment(matchedText, mode);
    }

    /**
     * 建立並預編譯系統內建的 12 類結構化機敏偵測規則表。
     *
     * @return 不可變的分類與規則規格對照表
     */
    private static Map<SensitivityType, PatternRuleSpec> buildDefaultRules() {
        Map<SensitivityType, PatternRuleSpec> rules = new EnumMap<>(SensitivityType.class);

        // 1. 台灣國民身分證字號：英文字母 + 性別碼(1/2) + 8碼數字；無上下文 0.80 (MASK)、有上下文 1.00 (BLOCK)
        rules.put(SensitivityType.TW_NATIONAL_ID, new PatternRuleSpec(
            SensitivityType.TW_NATIONAL_ID,
            Pattern.compile("(?i)\\b[A-Z][12]\\d{8}\\b"),
            PatternChecksumValidators::isValidTaiwanNationalId,
            0.40,
            0.40,
            0.20,
            List.of("身分證", "身分證字號", "身份證", "國民身分證", "id", "national id", "roc id")
        ));

        // 2. 台灣新舊式居留證：第二碼為 8/9（新制）或 A-D（舊制）；無上下文 0.80、有上下文 1.00
        rules.put(SensitivityType.TW_RESIDENT_CERTIFICATE, new PatternRuleSpec(
            SensitivityType.TW_RESIDENT_CERTIFICATE,
            Pattern.compile("(?i)\\b[A-Z](?:[89]|[A-D])\\d{8}\\b"),
            PatternChecksumValidators::isValidTaiwanResidentCertificate,
            0.40,
            0.40,
            0.20,
            List.of("居留證", "統一證號", "外僑", "arc", "resident")
        ));

        // 3. 台灣公司統一編號（8碼）：因隨機8位數字撞號率較高(1/5)，無上下文僅 0.60 (AUDIT)，出現「統編／發票」才升至 0.95 (BLOCK)
        rules.put(SensitivityType.TW_UNIFIED_BUSINESS_NO, new PatternRuleSpec(
            SensitivityType.TW_UNIFIED_BUSINESS_NO,
            Pattern.compile("\\b\\d{8}\\b"),
            PatternChecksumValidators::isValidTaiwanUnifiedBusinessNo,
            0.30,
            0.30,
            0.35,
            List.of("統編", "統一編號", "營利事業", "發票", "tax id", "ubn", "gui")
        ));

        // 4. 台灣手機號碼：支援 +886 / 09xx 與連字號／空白分隔；無上下文 0.70、有上下文 0.95
        rules.put(SensitivityType.TW_MOBILE_PHONE, new PatternRuleSpec(
            SensitivityType.TW_MOBILE_PHONE,
            Pattern.compile("(?:\\+?886[- ]?9\\d{2}[- ]?\\d{3}[- ]?\\d{3}|\\b09\\d{2}[- ]?\\d{3}[- ]?\\d{3}\\b)"),
            value -> true,
            0.50,
            0.20,
            0.25,
            List.of("手機", "行動電話", "電話", "聯絡", "mobile", "phone", "tel")
        ));

        // 5. 台灣市話號碼：區碼 02–08 搭配分隔符號與 7–8 碼號碼；無上下文 0.55、有上下文 0.85
        rules.put(SensitivityType.TW_LANDLINE_PHONE, new PatternRuleSpec(
            SensitivityType.TW_LANDLINE_PHONE,
            Pattern.compile("\\b0[2-8][- )]\\d{3,4}[- ]?\\d{4}\\b"),
            value -> true,
            0.40,
            0.15,
            0.30,
            List.of("市話", "電話", "分機", "公司電話", "tel", "phone")
        ));

        // 6. 信用卡號：支援 4-4-4-4、Amex 4-6-5 與連續 13–16 碼，搭配 Luhn 演算法校驗；無上下文 0.80、有上下文 1.00
        rules.put(SensitivityType.CREDIT_CARD, new PatternRuleSpec(
            SensitivityType.CREDIT_CARD,
            Pattern.compile("\\b(?:\\d{4}[- ]?\\d{4}[- ]?\\d{4}[- ]?\\d{4}|\\d{4}[- ]?\\d{6}[- ]?\\d{5}|\\d{13,16})\\b"),
            PatternChecksumValidators::isValidCreditCardLuhn,
            0.40,
            0.40,
            0.20,
            List.of("信用卡", "卡號", "刷卡", "visa", "mastercard", "jcb", "credit card", "card")
        ));

        // 7. 電子郵件地址：標準 Email 格式；無上下文 0.70、有上下文 0.90
        rules.put(SensitivityType.EMAIL, new PatternRuleSpec(
            SensitivityType.EMAIL,
            Pattern.compile("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b"),
            value -> true,
            0.55,
            0.15,
            0.20,
            List.of("信箱", "電郵", "電子郵件", "email", "e-mail", "mail")
        ));

        // 8. 內部私有 IPv4：限 RFC 1918 (10/8, 172.16/12, 192.168/16) 與 127/8，公網 IP 直接排除；無上下文 0.60、有上下文 0.85
        rules.put(SensitivityType.INTERNAL_IP, new PatternRuleSpec(
            SensitivityType.INTERNAL_IP,
            Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b"),
            PatternChecksumValidators::isValidPrivateIpv4,
            0.35,
            0.25,
            0.25,
            List.of("內網", "伺服器", "主機", "位址", "ip", "host", "server", "internal")
        ));

        // 9. 雲端／AI 服務 API Key：AWS(AKIA)、Google(AIza)、GitHub(ghp_)、OpenAI(sk-) + 資訊熵 >= 3.2 排除假範例；無上下文即 0.90
        rules.put(SensitivityType.API_KEY, new PatternRuleSpec(
            SensitivityType.API_KEY,
            Pattern.compile("(?:AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{35}|ghp_[0-9A-Za-z]{36}|sk-[A-Za-z0-9_-]{20,})"),
            value -> PatternChecksumValidators.shannonEntropy(value) >= MIN_API_KEY_ENTROPY,
            0.50,
            0.40,
            0.10,
            List.of("api", "key", "token", "secret", "金鑰", "密鑰", "憑證")
        ));

        // 10. JWT 權杖：三段 Base64URL (eyJ...eyJ...) + 資訊熵 >= 3.5；無上下文即 0.90
        rules.put(SensitivityType.JWT_TOKEN, new PatternRuleSpec(
            SensitivityType.JWT_TOKEN,
            Pattern.compile("\\beyJ[A-Za-z0-9_-]{10,}\\.eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\b"),
            value -> PatternChecksumValidators.shannonEntropy(value) >= MIN_JWT_ENTROPY,
            0.55,
            0.35,
            0.10,
            List.of("jwt", "bearer", "authorization", "token", "權杖")
        ));

        // 11. PEM 格式私鑰標頭：一旦命中即視為極高風險 (1.00)
        rules.put(SensitivityType.PRIVATE_KEY, new PatternRuleSpec(
            SensitivityType.PRIVATE_KEY,
            Pattern.compile("-----BEGIN (?:RSA |EC |DSA |OPENSSH |ENCRYPTED )?PRIVATE KEY-----"),
            value -> true,
            0.95,
            0.05,
            0.0,
            List.of("private key", "私鑰", "pem")
        ));

        // 12. 資料庫或服務連線字串：JDBC URL 或含帳密之 mongodb/postgres/mysql/redis/amqp URI；無上下文 0.85、有上下文 1.00
        rules.put(SensitivityType.CONNECTION_STRING, new PatternRuleSpec(
            SensitivityType.CONNECTION_STRING,
            Pattern.compile("(?i)(?:jdbc:(?:postgresql|mysql|mariadb|oracle|sqlserver|h2):[^\\s\"']+|(?:mongodb(?:\\+srv)?|postgres(?:ql)?|mysql|redis|amqp)://[^\\s\"':]+:[^\\s\"'@]+@[^\\s\"']+)"),
            value -> true,
            0.55,
            0.30,
            0.15,
            List.of("datasource", "jdbc", "connection", "連線字串", "資料庫", "password")
        ));

        return Map.copyOf(rules);
    }
}
