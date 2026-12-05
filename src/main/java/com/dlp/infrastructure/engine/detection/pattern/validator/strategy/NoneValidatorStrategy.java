package com.dlp.infrastructure.engine.detection.pattern.validator.strategy;

import com.dlp.infrastructure.engine.detection.pattern.validator.PatternValidatorStrategy;

import java.util.Map;
import java.util.function.Predicate;

/**
 * 通用「無額外演算法校驗」策略（{@code NONE}）。
 * <p>
 * 適用於純格式規則（如手機、市話、Email、PEM 私鑰標頭、連線字串或企業內部編號），
 * 格式初篩通過即進入第三段上下文視窗評分。
 */
public final class NoneValidatorStrategy implements PatternValidatorStrategy {

    /** 驗證器開放代碼 */
    public static final String CODE = "NONE";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String description() {
        return "無額外演算法校驗：正則初篩符合即通過（適用於純格式規則與憑證標頭）";
    }

    @Override
    public Predicate<String> create(Map<String, Object> config) {
        return value -> true;
    }
}
