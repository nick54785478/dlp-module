package com.dlp.config.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 3 / Swagger UI 全域文件配置（Configuration Layer）。
 * <p>
 * 定義本 DLP 技術模組之 OpenAPI 文件中繼資料，啟動後可透過 {@code /swagger-ui.html}
 * 或 {@code /v3/api-docs} 檢視與互動測試所有表現層端點。
 */
@Configuration
public class OpenApiConfig {

    /**
     * 建立本 DLP 模組之 OpenAPI 規格定義 Bean。
     *
     * @return {@link OpenAPI} 設定實例
     */
    @Bean
    public OpenAPI dlpModuleOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("本地版 DLP 技術模組 API")
                        .version("v0.1.0")
                        .description("提供本地化機敏資料分層偵測（L1 規則校驗／上下文加權、選配 L2 本地 AI）、"
                                + "無金鑰不可逆遮罩、零明文去敏稽核與防護策略動態管理介面。"
                                + "系統啟動時自動建立預設台灣個資防護策略（policy-default-tw）。")
                        .license(new License().name("Apache 2.0")));
    }
}
