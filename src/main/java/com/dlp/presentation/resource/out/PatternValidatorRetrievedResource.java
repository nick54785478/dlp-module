package com.dlp.presentation.resource.out;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

/**
 * 單筆已註冊開放式驗證器描述回應載體（Outbound Resource / Pure Data Carrier）。
 *
 * @param code         開放式驗證器代碼
 * @param description  驗證器業務與演算法說明
 * @param configSchema 支援之 {@code validatorConfig} 參數結構說明
 */
@Schema(description = "單筆已註冊 L1 驗證器描述載體")
public record PatternValidatorRetrievedResource(
        String code,
        String description,
        Map<String, String> configSchema
) {
}
