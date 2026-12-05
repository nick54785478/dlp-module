package com.dlp.infrastructure.engine.detection.pattern.validator.strategy;

import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorStrategy;
import com.dlp.infrastructure.engine.detection.pattern.validator.support.PatternChecksumValidators;
import com.dlp.infrastructure.engine.detection.pattern.validator.support.ValidatorConfigHelper;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 參數化資訊熵（Shannon Entropy）隨機度校驗策略（{@code SHANNON_ENTROPY}）。
 * <p>
 * 適用於所有雲端平台 API Key、OAuth Token、JWT 與高熵密鑰偵測，透過 {@code validatorConfig.minEntropy}
 * 動態設定最低隨機度門檻（bits/char），自動淘汰如 {@code sk-aaaaaaaaaaaa...} 之重複字元假範例。
 */
public final class ShannonEntropyValidatorStrategy implements PatternValidatorStrategy {

    /** 驗證器開放代碼 */
    public static final String CODE = "SHANNON_ENTROPY";

    /** 設定參數鍵：必填最低資訊熵門檻（bits/char，須大於 0.0） */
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

    /**
     * 解析並檢核必填參數 {@code validatorConfig.minEntropy} 是否為嚴格大於 0 之合法數值。
     */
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
