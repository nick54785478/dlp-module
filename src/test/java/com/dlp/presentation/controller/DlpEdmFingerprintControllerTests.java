package com.dlp.presentation.controller;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dlp.application.port.out.EdmFingerprintReloaderPort;
import com.dlp.application.port.out.EdmFingerprintRepositoryPort;
import com.dlp.config.properties.DlpEdmProperties;
import com.dlp.infrastructure.engine.detection.edm.support.EdmTokenNormalizer;
import com.dlp.infrastructure.persistence.edm.repository.EdmFingerprintJpaRepository;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * {@link DlpEdmFingerprintController} 表現層端對端 REST API 整合測試（BL-10）。
 * <p>
 * 驗證 {@code /api/v1/dlp/edm-fingerprints} 完整 CRUD、{@code /batch} 批次匯入、
 * 重複衝突 409、查無資源 404 與禁止原始值匯入 400 標準錯誤回應。
 */
@SpringBootTest
@AutoConfigureMockMvc
class DlpEdmFingerprintControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DlpEdmProperties edmProperties;

    @Autowired
    private EdmFingerprintJpaRepository edmJpaRepository;

    @Autowired
    private EdmFingerprintRepositoryPort edmRepositoryPort;

    @Autowired
    private EdmFingerprintReloaderPort edmReloaderPort;

    private final List<String> createdHashes = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (String hash : createdHashes) {
            edmJpaRepository.findByFingerprintHash(hash)
                    .ifPresent(entity -> edmJpaRepository.deleteById(entity.getFingerprintId()));
        }
        createdHashes.clear();
        edmReloaderPort.reload(edmRepositoryPort.findAllEnabled());
    }

    /**
     * Feature: EDM 指紋庫管理 REST API 完整 CRUD、批次匯入與標準錯誤碼驗證
     * Scenario: 依序呼叫單筆新增、查詢、更新、刪除、批次匯入及錯誤請求時皆回傳預期 HTTP 狀態碼與零明文欄位
     *   Given 系統以預設 allow-raw-import=false 啟動並預載 5 筆啟動種子指紋
     *   When 呼叫 /api/v1/dlp/edm-fingerprints 各端點（含重複 409、查無 404、原值 400）
     *   Then 正常操作回傳 201/200/204 且異動即時生效，錯誤請求回傳標準 ErrorOccurredResource 錯誤碼
     */
    @Test
    void shouldManageEdmFingerprintsAndBatchImportViaRestApiWithProperErrorCodes() throws Exception {
        String hashSingle = EdmTokenNormalizer.fingerprintRaw(
                "REST-VIP-0001", edmProperties.getSalt(), edmProperties.isStripSeparators());
        String hashBatch = EdmTokenNormalizer.fingerprintRaw(
                "REST-VIP-0002", edmProperties.getSalt(), edmProperties.isStripSeparators());
        createdHashes.add(hashSingle);
        createdHashes.add(hashBatch);

        // 1. POST 單筆預先雜湊指紋 → 201 Created
        String createBody = """
                {
                  "fingerprintHash": "%s",
                  "datasetName": "REST_VIP",
                  "externalRefId": "CRM-REST-01",
                  "maskedHint": "RES****001",
                  "description": "REST 單筆匯入驗證",
                  "enabled": true
                }
                """.formatted(hashSingle);
        MvcResult createResult = mockMvc.perform(post("/api/v1/dlp/edm-fingerprints")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fingerprintHash").value(hashSingle))
                .andExpect(jsonPath("$.datasetName").value("REST_VIP"))
                .andExpect(jsonPath("$.externalRefId").value("CRM-REST-01"))
                .andExpect(jsonPath("$.maskedHint").value("RES****001"))
                .andExpect(jsonPath("$.builtIn").value(false))
                .andReturn();

        String createdId = extractJsonString(createResult.getResponse().getContentAsString(), "fingerprintId");

        // 2. 重複 POST 相同指紋 → 409 Conflict
        mockMvc.perform(post("/api/v1/dlp/edm-fingerprints")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("DLP_EDM_FINGERPRINT_CONFLICT"));

        // 3. 預設關閉 allow-raw-import 時送 rawValue → 400 Bad Request
        String rawAttemptBody = """
                {
                  "rawValue": "SHOULD-BE-REJECTED",
                  "datasetName": "REST_VIP",
                  "enabled": true
                }
                """;
        mockMvc.perform(post("/api/v1/dlp/edm-fingerprints")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rawAttemptBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("DLP_INVALID_ARGUMENT"));

        // 4. GET 單筆查詢與分頁檢索 → 200 OK
        mockMvc.perform(get("/api/v1/dlp/edm-fingerprints/{id}", createdId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fingerprintId").value(createdId));

        mockMvc.perform(get("/api/v1/dlp/edm-fingerprints")
                        .param("datasetName", "REST_VIP")
                        .param("enabledOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(1))
                .andExpect(jsonPath("$.items", hasSize(1)));

        // 5. PUT 更新停用 → 200 OK
        String updateBody = """
                {
                  "datasetName": "REST_VIP",
                  "externalRefId": "CRM-REST-01",
                  "maskedHint": "RES****001",
                  "description": "已停用",
                  "enabled": false
                }
                """;
        mockMvc.perform(put("/api/v1/dlp/edm-fingerprints/{id}", createdId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        // 6. POST /batch 批次匯入（含 1 筆新指紋 + 1 筆已存在指紋）→ 201 Created
        String batchBody = """
                {
                  "datasetName": "REST_VIP",
                  "skipDuplicates": true,
                  "enabled": true,
                  "items": [
                    { "fingerprintHash": "%s", "externalRefId": "CRM-REST-02", "maskedHint": "RES****002" },
                    { "fingerprintHash": "%s", "externalRefId": "CRM-REST-01-DUP" }
                  ]
                }
                """.formatted(hashBatch, hashSingle);
        mockMvc.perform(post("/api/v1/dlp/edm-fingerprints/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.importedCount").value(1))
                .andExpect(jsonPath("$.skippedDuplicateCount").value(1))
                .andExpect(jsonPath("$.totalActiveFingerprints", greaterThanOrEqualTo(2)));

        // 7. DELETE 刪除自訂指紋 → 204 No Content，再查詢回傳 404 Not Found
        mockMvc.perform(delete("/api/v1/dlp/edm-fingerprints/{id}", createdId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/dlp/edm-fingerprints/{id}", createdId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("DLP_EDM_FINGERPRINT_NOT_FOUND"));
    }

    private static String extractJsonString(String json, String fieldName) {
        String key = "\"" + fieldName + "\":\"";
        int start = json.indexOf(key);
        if (start < 0) {
            throw new IllegalStateException("Field not found in response JSON: " + fieldName);
        }
        int valStart = start + key.length();
        int valEnd = json.indexOf('"', valStart);
        return json.substring(valStart, valEnd);
    }
}
