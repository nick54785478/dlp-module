package com.dlp.infrastructure.engine.shared;

import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.pattern.Re2jPatternDetectionEngine;
import com.google.re2j.Pattern;
import java.util.List;
import java.util.function.Predicate;

/**
 * 單條 L1 正則規則與三段式評分規格定義。
 * <p>
 * 結合 Google RE2/J 預編譯正則模式、選配之確定性演算法驗證函式與上下文關鍵字清單，
 * 供 {@link Re2jPatternDetectionEngine} 執行低延遲、無 ReDoS 風險的結構化機敏偵測。
 *
 * @param sensitivityType      對應機敏資料分類
 * @param compiledPattern      預編譯之 RE2/J 線性正則模式
 * @param validator            第二段演算法驗證器（傳入命中字串，回傳 false 則淘汰假陽性）
 * @param baseScore            第一段正則初篩基礎分數
 * @param validationBoostScore 第二段演算法驗證通過加權分數
 * @param contextBoostScore    第三段上下文關鍵字命中加權分數
 * @param contextKeywords      上下文視窗關聯關鍵字清單
 */
public record PatternRuleSpec(
        SensitivityType sensitivityType,
        Pattern compiledPattern,
        Predicate<String> validator,
        double baseScore,
        double validationBoostScore,
        double contextBoostScore,
        List<String> contextKeywords
) {
}
