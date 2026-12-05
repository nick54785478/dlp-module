package com.dlp.infrastructure.engine.detection.pattern.validator;

import com.dlp.infrastructure.engine.detection.pattern.PatternChecksumValidators;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 參數化資訊熵（Shannon Entropy）隨機度校驗策略（{@code SHANNON_ENTROPY}）。
 * <p>
 * 適用於所有雲端平台 API Key、OAuth Token、JWT 與高熵密鑰偵測，透過 {@code validatorConfig.minEntropy}
 * 動態設定最低隨機度門檻（bits/char），自動淘汰重複字元假範例。
 */
public final class ShannonEntropyValidatorStrategy implements PatternValidatorStrategy {

    public static final String CODE = "SHANNON_ENTROPY";
    public static final String KEY_MIN_ENTROPY = "minEntropy";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String description() {
        return "參數化資訊熵隨機度校驗（bits/char），免寫碼擴充各類雲端 API Key、Secret 與 JWT 憑證";
    }

    @Override
    public Map<String, String> configSchema() {
        return Map.of(KEY_MIN_ENTROPY, "number (> 0.0, required), e.g. 3.2 for API Keys or 3.5 for JWT");
    }

    @Override
    public void validateConfig(Map<String, Object> config) {
        extractMinEntropy(config);
    }

    @Override
    public Predicate<String> create(Map<String, Object> config) {
        double threshold = extractMinEntropy(config);
        return value -> PatternChecksumValidators.shannonEntropy(value) >= threshold;
    }

    private static double extractMinEntropy(Map<String, Object> config) {
        if (config == null || !config.containsKey(KEY_MIN_ENTROPY) || config.get(KEY_MIN_ENTROPY) == null) {
            throw new IllegalArgumentException(
                    "validatorConfig.minEntropy is required for SHANNON_ENTROPY validator");
        }
        double value = ValidatorConfigHelper.requireDouble(config, KEY_MIN_ENTROPY);
        if (Double.isNaN(value) || value <= 0.0) {
            throw new IllegalArgumentException("validatorConfig.minEntropy must be > 0.0");
        }
        return value;
    }
}
