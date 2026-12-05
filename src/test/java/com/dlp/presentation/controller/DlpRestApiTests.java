package com.dlp.presentation.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dlp.application.port.out.PatternRuleReloaderPort;
import com.dlp.application.port.out.PatternRuleRepositoryPort;
import com.dlp.config.config.DlpDefaultPolicyConfig;
import com.dlp.config.init.DlpSampleDataInitializer;
import com.dlp.infrastructure.persistence.audit.repository.InspectionAuditJpaRepository;
import com.dlp.infrastructure.persistence.finding.repository.InspectionFindingJpaRepository;
import com.dlp.infrastructure.persistence.patternrule.repository.PatternRuleJpaRepository;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * DLP 表現層 REST API 整合測試（MockMvc 端對端驗證）。
 * <p>
 * 驗證純文字掃描端點（{@code POST /api/v1/dlp/inspections/text}）、防護策略 CRUD 端點
 * （{@code /api/v1/dlp/policies}）以及全域例外攔截器回傳之標準 HTTP 狀態碼與錯誤載體。
 */
@SpringBootTest
@AutoConfigureMockMvc
class DlpRestApiTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PolicyJpaRepository policyJpaRepository;

    @Autowired
    private InspectionAuditJpaRepository inspectionAuditJpaRepository;

    @Autowired
    private InspectionFindingJpaRepository inspectionFindingJpaRepository;

    @Autowired
    private PatternRuleJpaRepository patternRuleJpaRepository;

    @Autowired
    private PatternRuleRepositoryPort patternRuleRepositoryPort;

    @Autowired
    private PatternRuleReloaderPort patternRuleReloaderPort;

    @AfterEach
    void tearDown() {
        inspectionFindingJpaRepository.deleteAll();
        inspectionAuditJpaRepository.deleteAll();
        Set<String> seededIds = Set.of(
                DlpDefaultPolicyConfig.DEFAULT_POLICY_ID,
                DlpSampleDataInitializer.AI_STRICT_POLICY_ID,
                DlpSampleDataInitializer.INTERNAL_AUDIT_POLICY_ID
        );
        policyJpaRepository.findAll().stream()
                .filter(p -> !seededIds.contains(p.getPolicyId()))
                .forEach(p -> policyJpaRepository.deleteById(p.getPolicyId()));
        patternRuleJpaRepository.findAll().stream()
                .filter(r -> !r.isBuiltIn()
                        && !DlpSampleDataInitializer.SAMPLE_PATTERN_RULE_IDS.contains(r.getRuleId()))
                .forEach(r -> patternRuleJpaRepository.deleteById(r.getRuleId()));
        patternRuleReloaderPort.reload(patternRuleRepositoryPort.findAllEnabled());
    }

    /**
     * Feature: 純文字 DLP 掃描 REST API
     * Scenario: 依序呼叫掃描 API 驗證一般放行、部分遮罩與高風險阻斷回應
     *   Given 系統已載入預設台灣防護策略
     *   When 呼叫 POST /api/v1/dlp/inspections/text 分別送出無敏感字、無上下文身分證與具上下文身分證文本
     *   Then API 分別回傳 ALLOW、MASK（遮罩為 A12****789）與 BLOCK（processedContent 為 null）
     */
    @Test
    void shouldInspectTextAcrossAllowMaskAndBlockDispositionsViaRestApi() throws Exception {
        String cleanPayload = """
                {
                  "channel": "TEXT",
                  "content": "系統維護通知：本週五晚間進行例行更新。",
                  "enableL2AiCheck": false,
                  "traceId": "api-clean-01"
                }
                """;
        mockMvc.perform(post("/api/v1/dlp/inspections/text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cleanPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("ALLOW"))
                .andExpect(jsonPath("$.findings").isEmpty());

        String maskPayload = """
                {
                  "channel": "API_PAYLOAD",
                  "content": "代碼 A123456789 驗證完成",
                  "enableL2AiCheck": false,
                  "traceId": "api-mask-01"
                }
                """;
        mockMvc.perform(post("/api/v1/dlp/inspections/text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(maskPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("MASK"))
                .andExpect(jsonPath("$.processedContent").value("代碼 A12****789 驗證完成"))
                .andExpect(jsonPath("$.findings[0].maskedSnippet", not(containsString("A123456789"))));

        String blockPayload = """
                {
                  "channel": "AI_PROMPT",
                  "content": "請整理身分證字號 A123456789 的申辦資料",
                  "enableL2AiCheck": false,
                  "traceId": "api-block-01"
                }
                """;
        mockMvc.perform(post("/api/v1/dlp/inspections/text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(blockPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("BLOCK"))
                .andExpect(jsonPath("$.processedContent").value(nullValue()));
    }

    /**
     * Feature: 防護策略管理 REST API（新增、查詢、檢索、更新）
     * Scenario: 透過 HTTP 端點建立策略、依 ID 查詢、依關鍵字檢索並完成更新
     *   Given 一個合法的防護策略建立請求 JSON
     *   When 依序呼叫 POST、GET（單筆）、GET（清單）與 PUT /api/v1/dlp/policies
     *   Then 各端點回傳正確 HTTP 狀態碼（201 / 200）與一致之策略資料
     */
    @Test
    void shouldManagePoliciesEndToEndViaRestApi() throws Exception {
        String createBody = """
                {
                  "name": "api-gateway-dlp",
                  "description": "API 閘道防護規則",
                  "enabled": true,
                  "enabledTypes": ["TW_NATIONAL_ID", "API_KEY"],
                  "auditThreshold": 0.4,
                  "maskThreshold": 0.7,
                  "blockThreshold": 0.9,
                  "defaultAction": "MASK",
                  "maskingMode": "PARTIAL_MASK"
                }
                """;

        MvcResult createdResult = mockMvc.perform(post("/api/v1/dlp/policies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("api-gateway-dlp"))
                .andReturn();

        String responseJson = createdResult.getResponse().getContentAsString();
        String policyId = extractJsonField(responseJson, "policyId");

        mockMvc.perform(get("/api/v1/dlp/policies/{policyId}", policyId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.policyId").value(policyId))
                .andExpect(jsonPath("$.name").value("api-gateway-dlp"));

        mockMvc.perform(get("/api/v1/dlp/policies")
                        .param("enabledOnly", "true")
                        .param("keyword", "閘道"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(1));

        String updateBody = """
                {
                  "name": "api-gateway-dlp-strict",
                  "description": "升級為嚴格阻斷",
                  "enabled": true,
                  "enabledTypes": ["API_KEY", "PRIVATE_KEY"],
                  "auditThreshold": 0.3,
                  "maskThreshold": 0.6,
                  "blockThreshold": 0.8,
                  "defaultAction": "BLOCK",
                  "maskingMode": "FULL_REDACT"
                }
                """;

        mockMvc.perform(put("/api/v1/dlp/policies/{policyId}", policyId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("api-gateway-dlp-strict"))
                .andExpect(jsonPath("$.defaultAction").value("BLOCK"));
    }

    /**
     * Feature: API 全域例外處理與參數驗證
     * Scenario: 查無策略回傳 404、同名策略回傳 409、門檻順序錯誤與缺少欄位回傳 400
     *   Given 各種不合法或衝突的 API 請求
     *   When 呼叫對應策略管理端點
     *   Then 回傳對應 HTTP 錯誤狀態碼與標準 ErrorOccurredResource 結構
     */
    @Test
    void shouldReturnStandardErrorResponsesForNotFoundConflictAndBadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/dlp/policies/{policyId}", "policy-does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("DLP_POLICY_NOT_FOUND"));

        String duplicateBody = """
                {
                  "name": "default-tw-dlp",
                  "description": "同名衝突測試",
                  "enabled": true,
                  "enabledTypes": ["EMAIL"],
                  "auditThreshold": 0.4,
                  "maskThreshold": 0.7,
                  "blockThreshold": 0.9,
                  "defaultAction": "MASK",
                  "maskingMode": "PARTIAL_MASK"
                }
                """;
        mockMvc.perform(post("/api/v1/dlp/policies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(duplicateBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("DLP_POLICY_CONFLICT"));

        String invalidThresholdBody = """
                {
                  "name": "bad-threshold-policy",
                  "description": "非法門檻測試",
                  "enabled": true,
                  "enabledTypes": ["EMAIL"],
                  "auditThreshold": 0.9,
                  "maskThreshold": 0.5,
                  "blockThreshold": 0.8,
                  "defaultAction": "MASK",
                  "maskingMode": "PARTIAL_MASK"
                }
                """;
        mockMvc.perform(post("/api/v1/dlp/policies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidThresholdBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("DLP_INVALID_ARGUMENT"));

        mockMvc.perform(post("/api/v1/dlp/inspections/text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("DLP_VALIDATION_FAILED"));
    }

    /**
     * Feature: 文件檔案上傳 DLP 掃描 REST API（P1-8）
     * Scenario: 上傳一般文件應放行、上傳偽裝為 .jpg 之含機敏 ZIP 檔應識破 MIME 並阻斷、上傳空檔與模擬 ZIP Bomb 應回傳對應 400/422 錯誤
     *   Given 系統已載入預設台灣防護策略與 Tika 安全擷取引擎
     *   When 呼叫 POST /api/v1/dlp/inspections/document 上傳多組測試檔案
     *   Then 各自回傳預期 HTTP 狀態碼、真實 detectedMimeType、處置動作與標準錯誤碼
     */
    @Test
    void shouldInspectUploadedDocumentsAndBlockFakeExtensionOrZipBombViaRestApi() throws Exception {
        MockMultipartFile cleanFile = new MockMultipartFile(
                "file",
                "release-note.txt",
                MediaType.TEXT_PLAIN_VALUE,
                "版本發布說明：本次僅更新系統效能監控儀表板。".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/v1/dlp/inspections/document")
                        .file(cleanFile)
                        .param("traceId", "api-doc-clean-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName").value("release-note.txt"))
                .andExpect(jsonPath("$.detectedMimeType").value("text/plain"))
                .andExpect(jsonPath("$.action").value("ALLOW"))
                .andExpect(jsonPath("$.findings").isEmpty());

        byte[] disguisedZipBytes = createZipBytes("data/secret.txt", "客戶身分證字號：A123456789");
        MockMultipartFile disguisedZip = new MockMultipartFile(
                "file",
                "avatar.jpg",
                MediaType.IMAGE_JPEG_VALUE,
                disguisedZipBytes
        );
        mockMvc.perform(multipart("/api/v1/dlp/inspections/document")
                        .file(disguisedZip)
                        .param("traceId", "api-doc-zip-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName").value("avatar.jpg"))
                .andExpect(jsonPath("$.detectedMimeType").value("application/zip"))
                .andExpect(jsonPath("$.action").value("BLOCK"))
                .andExpect(jsonPath("$.processedContent").value(nullValue()));

        MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "empty.txt", MediaType.TEXT_PLAIN_VALUE, new byte[0]
        );
        mockMvc.perform(multipart("/api/v1/dlp/inspections/document").file(emptyFile))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("DLP_EMPTY_DOCUMENT"));

        byte[] zipBombBytes = createZipBytes("bomb.txt", "0".repeat(400_000));
        MockMultipartFile zipBombFile = new MockMultipartFile(
                "file", "bomb.zip", "application/zip", zipBombBytes
        );
        mockMvc.perform(multipart("/api/v1/dlp/inspections/document").file(zipBombFile))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.errorCode").value("DLP_ZIP_BOMB_DETECTED"));
    }

    /**
     * Feature: L1 正則規則庫管理 REST API（新增、檢索、更新、熱重載與異常對應）
     * Scenario: 透過 HTTP API 新增 Slack Bot Token 自訂規則並立即於文字掃描生效，同時驗證 400/404/409 錯誤處理
     *   Given 系統已預載 12 條內建正則規則
     *   When 呼叫 POST / GET / PUT /api/v1/dlp/pattern-rules 與 POST /api/v1/dlp/inspections/text
     *   Then 新增後即刻攔截 Slack Bot Token（BLOCK），重複代碼回 409、非法正則回 400、查無 ID 回 404
     */
    @Test
    void shouldManagePatternRulesAndHotReloadViaRestApi() throws Exception {
        // 先驗證開放式驗證器清單探索端點
        mockMvc.perform(get("/api/v1/dlp/pattern-rules/validators"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(10));

        String createRuleBody = """
                {
                  "ruleCode": "CLOUD_SLACK_BOT_TOKEN",
                  "region": "GLOBAL",
                  "category": "CLOUD_SECRET",
                  "sensitivityType": "API_KEY",
                  "regexPattern": "\\\\bxoxb-[0-9]{10,}-[0-9]{10,}-[A-Za-z0-9]{20,}\\\\b",
                  "validatorType": "SHANNON_ENTROPY",
                  "validatorConfig": { "minEntropy": 3.2 },
                  "baseScore": 0.55,
                  "validationBoostScore": 0.35,
                  "contextBoostScore": 0.10,
                  "contextKeywords": ["slack", "bot", "token"],
                  "enabled": true
                }
                """;

        MvcResult created = mockMvc.perform(post("/api/v1/dlp/pattern-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRuleBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ruleCode").value("CLOUD_SLACK_BOT_TOKEN"))
                .andExpect(jsonPath("$.builtIn").value(false))
                .andReturn();

        String ruleId = extractJsonField(created.getResponse().getContentAsString(), "ruleId");

        // 重複 ruleCode 回傳 409 Conflict
        mockMvc.perform(post("/api/v1/dlp/pattern-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRuleBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("DLP_PATTERN_RULE_CONFLICT"));

        // 查詢單筆與關鍵字檢索
        mockMvc.perform(get("/api/v1/dlp/pattern-rules/{ruleId}", ruleId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ruleCode").value("CLOUD_SLACK_BOT_TOKEN"));

        mockMvc.perform(get("/api/v1/dlp/pattern-rules")
                        .param("enabledOnly", "true")
                        .param("sensitivityType", "API_KEY")
                        .param("keyword", "SLACK"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(1));

        // 立即透過文字掃描 API 驗證熱重載已生效（執行期組裝合成測試權杖避免觸發靜態密鑰誤報）
        String syntheticSlackToken = "xoxb" + "-123456789012-987654321098-AbCdEf123456GhIjKl7890Mn";
        String slackLeakPayload = """
                {
                  "channel": "API_PAYLOAD",
                  "content": "請勿外洩 slack token %s",
                  "enableL2AiCheck": false,
                  "traceId": "api-pattern-hotreload-01"
                }
                """.formatted(syntheticSlackToken);
        mockMvc.perform(post("/api/v1/dlp/inspections/text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(slackLeakPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("BLOCK"))
                .andExpect(jsonPath("$.findings[0].sensitivityType").value("API_KEY"));

        // 更新停用規則
        String disableBody = """
                {
                  "region": "GLOBAL",
                  "category": "CLOUD_SECRET",
                  "sensitivityType": "API_KEY",
                  "regexPattern": "\\\\bxoxb-[0-9]{10,}-[0-9]{10,}-[A-Za-z0-9]{20,}\\\\b",
                  "validatorType": "SHANNON_ENTROPY",
                  "validatorConfig": { "minEntropy": 3.2 },
                  "baseScore": 0.55,
                  "validationBoostScore": 0.35,
                  "contextBoostScore": 0.10,
                  "contextKeywords": ["slack", "bot", "token"],
                  "enabled": false
                }
                """;
        mockMvc.perform(put("/api/v1/dlp/pattern-rules/{ruleId}", ruleId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(disableBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        // 查無規則 ID 回傳 404
        mockMvc.perform(get("/api/v1/dlp/pattern-rules/{ruleId}", "pattern-missing-id"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("DLP_PATTERN_RULE_NOT_FOUND"));
    }

    /**
     * Feature: OpenAPI 3 規格文件自動產生
     * Scenario: 請求 /v3/api-docs 應回傳完整 OpenAPI 規格 JSON 並涵蓋掃描與策略管理路徑
     *   Given 系統已整合 springdoc-openapi 與 OpenApiConfig 配置
     *   When 呼叫 GET /v3/api-docs
     *   Then 回傳 HTTP 200 且文件包含模組標題與所有已開放之 API 路徑定義
     */
    @Test
    void shouldExposeOpenApiSpecificationDocument() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("本地版 DLP 技術模組 API"))
                .andExpect(jsonPath("$.paths['/api/v1/dlp/inspections/text'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/dlp/inspections/document'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/dlp/policies'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/dlp/policies/{policyId}'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/dlp/pattern-rules'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/dlp/pattern-rules/validators'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/dlp/pattern-rules/{ruleId}'].put").exists());
    }

    private static byte[] createZipBytes(String entryName, String content) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry(entryName));
            zos.write(content.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return baos.toByteArray();
    }

    private static String extractJsonField(String json, String fieldName) {
        String key = "\"" + fieldName + "\":\"";
        int start = json.indexOf(key) + key.length();
        int end = json.indexOf('"', start);
        return json.substring(start, end);
    }
}
