package com.dlp.application.shared.dto;

import java.util.Map;

/**
 * 已註冊之 L1 正則規則驗證器描述資訊（DTO / Pure Data Carrier）。
 * <p>
 * 嚴格遵守 {@code N + Gotten + Result} 命名規範，供管理端動態查詢目前系統內建與外掛註冊的
 * 驗證器代碼、用途說明與可配置之 {@code validatorConfig} 參數結構。
 *
 * @param code         開放式驗證器代碼（如 {@code SHANNON_ENTROPY}、{@code WEIGHTED_MODULO}、{@code MOD97_IBAN}）
 * @param description  驗證器業務與演算法說明
 * @param configSchema 可用設定參數鍵與型別／範例說明
 */
public record PatternValidatorGottenResult(
        String code,
        String description,
        Map<String, String> configSchema
) {
}
