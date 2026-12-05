package com.dlp.infrastructure.engine.detection.pattern.validator;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * 開放式 L1 正則規則第二段驗證器註冊表（Open-Closed Registry）。
 * <p>
 * 取代封閉 {@code enum + switch} 寫法，透過策略介面 {@link PatternValidatorStrategy} 動態管理所有
 * 內建（參數化通用驗證器與台灣在地檢核器）及宿主專案外掛註冊之驗證器策略：
 * <ul>
 *   <li><strong>零修改擴充（OCP）</strong>：宿主專案新增任何 {@code PatternValidatorStrategy} Bean 即可自動掛載。</li>
 *   <li><strong>動態設定檢核（Function Configurable）</strong>：規則寫入前先呼叫對應策略之
 *       {@link PatternValidatorStrategy#validateConfig(Map)} 執行 Fail-Fast 檢核。</li>
 *   <li><strong>自我描述探索</strong>：透過 {@link #listStrategies()} 動態曝光全部可用驗證器代碼與參數結構。</li>
 * </ul>
 */
public class PatternValidatorRegistry {

    /**
     * 以大寫正規化代碼為鍵之不可變驗證器策略查找表
     */
    private final Map<String, PatternValidatorStrategy> strategies;

    /**
     * 依據傳入之策略集合建立不可變驗證器註冊表（同代碼策略以後註冊者覆蓋前者，支援宿主覆寫）。
     *
     * @param strategyCollection 已註冊之驗證器策略集合
     */
    public PatternValidatorRegistry(Collection<PatternValidatorStrategy> strategyCollection) {
        Objects.requireNonNull(strategyCollection, "strategyCollection must not be null");
        Map<String, PatternValidatorStrategy> index = new LinkedHashMap<>();
        for (PatternValidatorStrategy strategy : strategyCollection) {
            Objects.requireNonNull(strategy, "strategy must not be null");
            String normalizedCode = normalizeCode(strategy.code());
            index.put(normalizedCode, strategy);
        }
        this.strategies = Map.copyOf(index);
    }

    /**
     * 建立僅含系統內建 10 組預設驗證器策略之註冊表（供純單元測試或無 Spring 環境使用）。
     *
     * @return 含內建策略之驗證器註冊表
     */
    public static PatternValidatorRegistry withBuiltInDefaults() {
        return new PatternValidatorRegistry(BuiltInPatternValidatorStrategies.all());
    }

    /**
     * 驗證指定驗證器代碼是否已註冊，並透過該策略檢核 {@code validatorConfig} 參數合法性。
     *
     * @param validatorCode 開放式驗證器代碼
     * @param config        驗證器動態參數映射
     * @throws IllegalArgumentException 當代碼未註冊或設定參數不合法時拋出
     */
    public void validate(String validatorCode, Map<String, Object> config) {
        PatternValidatorStrategy strategy = requireStrategy(validatorCode);
        strategy.validateConfig(config == null ? Map.of() : config);
    }

    /**
     * 依開放式驗證器代碼與動態參數建構執行期高速校驗函式。
     *
     * @param validatorCode 開放式驗證器代碼
     * @param config        驗證器動態參數映射
     * @return 接收命中字串並回傳是否通過校驗之 {@link Predicate}
     * @throws IllegalArgumentException 當代碼未註冊或設定參數不合法時拋出
     */
    public Predicate<String> resolve(String validatorCode, Map<String, Object> config) {
        PatternValidatorStrategy strategy = requireStrategy(validatorCode);
        Map<String, Object> safeConfig = config == null ? Map.of() : config;
        strategy.validateConfig(safeConfig);
        return strategy.create(safeConfig);
    }

    /**
     * 取得目前註冊表中所有可用的驗證器策略（依代碼字母順序排序）。
     *
     * @return 已註冊驗證器策略不可變清單
     */
    public List<PatternValidatorStrategy> listStrategies() {
        return strategies.values().stream()
                .sorted(Comparator.comparing(s -> normalizeCode(s.code())))
                .toList();
    }

    /**
     * 依正規化代碼取得對應之驗證器策略；查無時拋出含可用代碼清單之 {@link IllegalArgumentException}。
     *
     * @param validatorCode 原始驗證器代碼
     * @return 對應之 {@link PatternValidatorStrategy}
     */
    private PatternValidatorStrategy requireStrategy(String validatorCode) {
        String normalized = normalizeCode(validatorCode);
        PatternValidatorStrategy strategy = strategies.get(normalized);
        if (strategy == null) {
            throw new IllegalArgumentException(
                    "Unknown pattern validatorType: " + normalized + ". Available validators: " + strategies.keySet());
        }
        return strategy;
    }

    /**
     * 驗證器代碼正規化（去首尾空白並轉大寫），拒絕空白代碼。
     *
     * @param code 原始代碼字串
     * @return 正規化後之大寫代碼
     */
    private static String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("validatorType must not be null or blank");
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }
}
