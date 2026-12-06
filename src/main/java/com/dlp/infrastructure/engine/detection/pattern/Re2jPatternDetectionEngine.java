package com.dlp.infrastructure.engine.detection.pattern;

import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.engine.detection.pattern.catalog.BuiltInPatternRuleCatalog;
import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorRegistry;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import com.dlp.infrastructure.engine.detection.pattern.model.PatternRuleSpec;
import com.dlp.infrastructure.engine.detection.pattern.model.PatternScoreOverride;
import com.google.re2j.Matcher;
import com.google.re2j.Pattern;
import com.google.re2j.PatternSyntaxException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/**
 * L1 結構化機敏資料偵測引擎（Google RE2/J + 可插拔演算法校驗 + 上下文視窗加權 + 無鎖原子熱重載）。
 * <p>
 * 本類別是實際執行「結構化機敏資料偵測」的核心引擎，專司偵測與評分、不耦合遮罩引擎：
 * <ol>
 *   <li><strong>一對多規則快照</strong>：以 {@link AtomicReference} 持有不可變
 *       {@code Map<SensitivityType, List<PatternRuleSpec>>}，同一機敏大類（如 {@code API_KEY}）下可掛載多條
 *       雲端／跨國規則（AWS、GCP、Stripe、Slack 等），高併發掃描零 DB 查詢、零鎖競爭。</li>
 *   <li><strong>線性自動機零 ReDoS</strong>：所有正則均透過 Google RE2/J 編譯，寫入前透過
 *       {@link #validateRegex(String)} 預檢語法合法性。</li>
 *   <li><strong>無鎖 Copy-on-Write 熱重載</strong>：透過 {@link #reload(List)} 於背景完成新快照分組後原子切換，
 *       維運人員透過 API 新增或停用規則時免重啟即時生效。</li>
 *   <li><strong>純偵測職責（方案 A 解耦）</strong>：僅輸出純粹 {@link DetectionMatch}，
 *       零明文證據統一由 {@code infrastructure/adapter} 層協調遮罩引擎組裝。</li>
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
     * 執行期無鎖讀取之預編譯規則快照（一對多：單一機敏大類可掛載多條規則）
     */
    private final AtomicReference<Map<SensitivityType, List<PatternRuleSpec>>> snapshotRef;

    /**
     * 建立並預編譯系統內建之 12 條預設 L1 結構化機敏偵測規則（啟動期可再由資料庫初始化器熱載入最新啟用規則）。
     */
    public Re2jPatternDetectionEngine() {
        PatternValidatorRegistry builtInRegistry = PatternValidatorRegistry.withBuiltInDefaults();
        List<PatternRuleSpec> builtInSpecs = BuiltInPatternRuleCatalog.defaults().stream()
                .map(def -> new PatternRuleSpec(
                        def.ruleCode(),
                        def.sensitivityType(),
                        compileRegex(def.regexPattern()),
                        builtInRegistry.resolve(def.validatorType(), def.validatorConfig()),
                        def.baseScore(),
                        def.validationBoostScore(),
                        def.contextBoostScore(),
                        def.contextKeywords()
                ))
                .toList();
        this.snapshotRef = new AtomicReference<>(groupImmutableSnapshot(builtInSpecs));
    }

    /**
     * 使用 Google RE2/J 預檢正則語法是否合法可編譯（拒絕不合法或具回溯語法之正則）。
     *
     * @param regexPattern 待預檢之正則表達式字串
     * @throws IllegalArgumentException 當正則空白或無法通過 RE2/J 編譯時拋出
     */
    public static void validateRegex(String regexPattern) {
        compileRegex(regexPattern);
    }

    /**
     * 編譯 RE2/J 正則表達式並將語法錯誤轉換為標準 {@link IllegalArgumentException}。
     *
     * @param regexPattern 正則表達式字串
     * @return 預編譯完成之 RE2/J {@link Pattern}
     * @throws IllegalArgumentException 當正則空白或語法不被 RE2/J 支援時拋出
     */
    public static Pattern compileRegex(String regexPattern) {
        if (regexPattern == null || regexPattern.isBlank()) {
            throw new IllegalArgumentException("regexPattern must not be null or blank");
        }
        try {
            return Pattern.compile(regexPattern);
        } catch (PatternSyntaxException ex) {
            throw new IllegalArgumentException("Invalid RE2/J regex pattern: " + ex.getMessage(), ex);
        }
    }

    /**
     * 以無鎖原子切換方式熱重載所有啟用中之 L1 正則偵測規則快照。
     *
     * @param specs 最新啟用且已預編譯完成之規則規格清單
     */
    public void reload(List<PatternRuleSpec> specs) {
        Objects.requireNonNull(specs, "specs must not be null");
        snapshotRef.set(groupImmutableSnapshot(specs));
    }

    /**
     * 取得目前線上快照中生效中之正則規則總數。
     *
     * @return 啟用規則筆數
     */
    public int activeRuleCount() {
        return snapshotRef.get().values().stream()
                .mapToInt(List::size)
                .sum();
    }

    /**
     * 依策略啟用的機敏資料分類清單執行 L1 結構化規則掃描（沿用全域預設分數與上下文關鍵字）。
     * <p>
     * 僅會執行 {@code enabledTypes} 中有勾選且存在於當前快照的規則清單；
     * 未勾選的分類將直接略過不掃描。
     *
     * @param content      待掃描純文字內容
     * @param enabledTypes 策略啟用偵測的機敏資料分類集合（開關清單）
     * @return 所有通過演算法校驗之純命中結果清單（每筆包含分類、區間與綜合信心分數）
     */
    public List<DetectionMatch> scan(String content, Set<SensitivityType> enabledTypes) {
        return scan(content, enabledTypes, Map.of());
    }

    /**
     * 依策略啟用的機敏資料分類與策略級規則覆寫表執行 L1 結構化規則掃描。
     * <p>
     * 覆寫規則採 O(1) 記憶體查表，不需重新編譯任何 RE2/J 正則：
     * <ul>
     *   <li>若 {@code overrides} 對指定大類設定 {@code enabled = false}，則本次掃描略過該大類。</li>
     *   <li>若 {@code enabled = true}，則覆寫三段評分權重；覆寫 {@code contextKeywords} 非空時取代全域預設關鍵字，
     *       為空清單時沿用全域規則預設關鍵字。</li>
     * </ul>
     *
     * @param content      待掃描純文字內容
     * @param enabledTypes 策略啟用偵測的機敏資料分類集合（開關清單）
     * @param overrides    策略級規則覆寫對照表（可為 {@code null} 或空 Map）
     * @return 所有通過演算法校驗之純命中結果清單（每筆包含分類、區間與綜合信心分數）
     */
    public List<DetectionMatch> scan(
            String content,
            Set<SensitivityType> enabledTypes,
            Map<SensitivityType, PatternScoreOverride> overrides
    ) {
        if (content == null || content.isEmpty() || enabledTypes == null || enabledTypes.isEmpty()) {
            return List.of();
        }
        Map<SensitivityType, List<PatternRuleSpec>> snapshot = snapshotRef.get();
        Map<SensitivityType, PatternScoreOverride> safeOverrides = overrides == null ? Map.of() : overrides;
        // 預先轉小寫一份，供所有規則的上下文視窗比對重複使用，避免迴圈內反覆配置字串
        String lowerContent = content.toLowerCase(Locale.ROOT);
        List<DetectionMatch> matches = new ArrayList<>();

        // 依策略勾選的大類逐一查表，並遍歷該大類下所有啟用規則（支援一對多雲端／跨國規則）
        for (SensitivityType type : enabledTypes) {
            PatternScoreOverride override = safeOverrides.get(type);
            if (override != null && !override.enabled()) {
                continue;
            }
            List<PatternRuleSpec> specs = snapshot.get(type);
            if (specs == null || specs.isEmpty()) {
                continue;
            }
            for (PatternRuleSpec spec : specs) {
                scanSingleRule(content, lowerContent, spec, override, matches);
            }
        }
        return matches;
    }

    /**
     * 針對單條正則規則執行三段式偵測（第一段格式初篩 → 第二段演算法校驗 → 第三段上下文加權）。
     *
     * @param content      原始待掃描純文字內容
     * @param lowerContent 預先轉小寫之待掃描內容（供上下文視窗關鍵字比對複用）
     * @param spec         預編譯完成之單條規則規格
     * @param override     對應大類之策略覆寫參數（若無覆寫則為 {@code null}）
     * @param out          累積純命中結果之輸出清單
     */
    private void scanSingleRule(
            String content,
            String lowerContent,
            PatternRuleSpec spec,
            PatternScoreOverride override,
            List<DetectionMatch> out
    ) {
        List<String> effectiveKeywords = resolveEffectiveKeywords(spec, override);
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
            boolean contextMatched = hasContextKeyword(lowerContent, start, end, effectiveKeywords);

            // 彙整三段分數（上限 1.0），輸出純 DetectionMatch（去敏證據交由 adapter 層統一產出）
            double totalScore = calculateScore(spec, override, validationPassed, contextMatched);
            out.add(new DetectionMatch(
                    spec.sensitivityType(),
                    new TextSpan(start, end),
                    new ConfidenceScore(totalScore),
                    DETECTOR_NAME
            ));
        }
    }

    /**
     * 解析單條規則最終生效之上下文關鍵字清單。
     * <p>
     * 當策略覆寫存在且其 {@code contextKeywords} 非空時採用策略自訂關鍵字；
     * 若覆寫不存在或覆寫清單為空，則回退沿用全域正則規則預設關鍵字。
     *
     * @param spec     全域正則規則規格
     * @param override 策略級覆寫規格（可為 {@code null}）
     * @return 最終生效之上下文關鍵字清單
     */
    private static List<String> resolveEffectiveKeywords(PatternRuleSpec spec, PatternScoreOverride override) {
        if (override != null && !override.contextKeywords().isEmpty()) {
            return override.contextKeywords();
        }
        return spec.contextKeywords();
    }

    /**
     * 依三段式評分公式計算單筆命中的綜合信心分數（取小數點後三位，上限封頂 1.0）。
     *
     * @param spec             全域規則規格（未覆寫時之預設三段權重）
     * @param override         策略級覆寫規格（非 {@code null} 時優先採用其三段權重）
     * @param validationPassed 第二段演算法校驗是否通過
     * @param contextMatched   第三段上下文視窗是否命中任一關聯詞
     * @return 綜合信心分數（0.0 ~ 1.0）
     */
    private double calculateScore(
            PatternRuleSpec spec,
            PatternScoreOverride override,
            boolean validationPassed,
            boolean contextMatched
    ) {
        double base = override != null ? override.baseScore() : spec.baseScore();
        double validationBoost = override != null ? override.validationBoostScore() : spec.validationBoostScore();
        double contextBoost = override != null ? override.contextBoostScore() : spec.contextBoostScore();

        double score = base;
        if (validationPassed) {
            score += validationBoost;
        }
        if (contextMatched) {
            score += contextBoost;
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
     * @param keywords     該規則對應之上下文關鍵字清單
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
     * 將規則清單依 {@link SensitivityType} 分組為完全不可變的快照 Map（供 {@link AtomicReference} 無鎖讀取）。
     *
     * @param specs 已預編譯之啟用規則規格清單
     * @return 不可變之「機敏大類 → 規則清單」映射表
     */
    private static Map<SensitivityType, List<PatternRuleSpec>> groupImmutableSnapshot(List<PatternRuleSpec> specs) {
        Map<SensitivityType, List<PatternRuleSpec>> mutable = new EnumMap<>(SensitivityType.class);
        for (PatternRuleSpec spec : specs) {
            mutable.computeIfAbsent(spec.sensitivityType(), ignored -> new ArrayList<>()).add(spec);
        }
        Map<SensitivityType, List<PatternRuleSpec>> frozen = new EnumMap<>(SensitivityType.class);
        for (Map.Entry<SensitivityType, List<PatternRuleSpec>> entry : mutable.entrySet()) {
            frozen.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        return Map.copyOf(frozen);
    }
}
