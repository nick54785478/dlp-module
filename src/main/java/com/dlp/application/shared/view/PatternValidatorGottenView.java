package com.dlp.application.shared.view;

import java.util.Map;

/**
 * 單筆已註冊驗證器描述之唯讀投影視圖（CQRS Read Projection / Pure Data Carrier）。
 *
 * @param code         開放式驗證器代碼
 * @param description  驗證器說明
 * @param configSchema 支援之 {@code validatorConfig} 參數鍵與格式說明
 */
public record PatternValidatorGottenView(
        String code,
        String description,
        Map<String, String> configSchema
) {
}
