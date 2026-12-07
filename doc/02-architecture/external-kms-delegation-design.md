# 外部 KMS／加密委派整合（External Data Protection）架構與實作設計書

> **對應排程**：**P2-10**（詳見 [implementation-roadmap.md](../01-overview/implementation-roadmap.md) 與 [backlog.md](../01-overview/backlog.md)）  
> **實作契約**：[ExternalDataProtectorPort.java](../../src/main/java/com/dlp/application/port/out/ExternalDataProtectorPort.java)（對應處置動作 `DispositionAction.DELEGATE_ENCRYPT`）  
> **核心原則**：**嚴守 DLP 與 KMS 職責邊界（Zero Key Custody）**——DLP 僅負責「偵測區間、最小片段委派、結果回填與異常保護」，絕不持有主金鑰、不執行本地對稱加密，亦絕不在外部服務故障時靜默放行明文（禁止 Fail-Open）。

---

## 1. 為什麼需要外部 KMS 委派機制？（與無金鑰遮罩的差異）

當策略判定風險分數落於中度風險區間（`maskThreshold <= score < blockThreshold`）時，系統提供兩種去敏處置路徑：

| 比較面向 | 本地無金鑰遮罩（`MASK`） | 外部 KMS 委派加密／代幣化（`DELEGATE_ENCRYPT`，P2-10） |
| :--- | :--- | :--- |
| **對應出站埠** | `DataMaskerPort` | **`ExternalDataProtectorPort`** |
| **可逆性** | **不可逆**（`PARTIAL_MASK`、`FULL_REDACT`、`ONE_WAY_HASH`） | **可逆**（依外部 KMS 授權解密還原，如 AES-GCM、FPE、Tokenization） |
| **金鑰託管歸屬** | 無金鑰 | **100% 由外部 KMS / HSM / Vault 託管**，DLP 不接觸金鑰明文 |
| **典型業務場景** | AI 對話提示詞、一般日誌、客服摘要、外部匯出報表 | 金融核心入庫前欄位加密、醫療病歷跨系統交換、需授權人員還原檢視的業務單據 |
| **現行狀態（P0–P2-9）** | ✅ 已完成（`DataMaskingEngine`） | 僅有 `DlpOptionalPortConfig` Fail-Closed 預設實作（回傳 HTTP `501`） |

> **金融合規與單向委派備註（Separation of Duties）**：依金融業安控基準與 PCI-DSS，透過 KMS 進行持久化加密／代幣化屬於**可逆去識別化（假名化，Reversible De-identification）**，而授權解密還原屬於**再識別化（Re-identification）**。本模組中的 `ExternalDataProtectorPort` 嚴格採**單向保護設計（僅提供 `protect`，不於 DLP 內建立 `decrypt` / `detokenize` 還原介面）**；授權業務人員需還原明文時，應由業務系統直接攜帶身分憑證向外部 KMS / Crypto Service 申請並記錄調閱稽核。完整「不可逆去識別化 vs 暫態 De-id/Re-id vs 持久化 KMS 假名化」與 EDM 免 KMS 說明請參閱 [outbound-ports.md](./outbound-ports.md#5-金融合規視角de-identification--re-identificationkms-邊界與-port-沿用指引)。

---

## 2. 端到端委派架構與執行流程

在六角形架構下，外部 KMS 呼叫細節完全隔離於 `infrastructure/external/kms/`，並由 `infrastructure/adapter/ExternalDataProtectorAdapter` 統一實作 `ExternalDataProtectorPort`：

```mermaid
sequenceDiagram
    autonumber
    participant SVC as InspectionCommandService<br/>(Application Layer)
    participant ADP as ExternalDataProtectorAdapter<br/>(Outbound Adapter)
    participant KMS as ExternalKmsClient<br/>(HttpExternalKmsClient)
    participant EXT as 外部 KMS / Tokenization Gateway
    participant MSK as DataMaskingEngine<br/>(僅 FALLBACK_MASK 降級使用)

    Note over SVC: highestScore 落於 [maskThreshold, blockThreshold)<br/>且 policy.defaultAction == DELEGATE_ENCRYPT
    SVC->>ADP: protect(originalContent, actionableFindings, traceId)
    ADP->>ADP: 1. 依 startIndex 排序並合併重疊／相鄰 TextSpan<br/>擷取互不重疊之最小待保護片段（items）
    ADP->>KMS: protectBatch(keyAlias, mode, items, traceId)
    KMS->>EXT: POST {base-url}{protect-path}<br/>Headers: Authorization, X-Trace-Id<br/>Body: { keyAlias, protectionMode, items[] }

    alt 外部 KMS 正常回應 (HTTP 200)
        EXT-->>KMS: 200 OK { provider, items: [{ itemId, protectedValue, keyVersion }] }
        KMS-->>ADP: KmsBatchProtectResult
        ADP->>ADP: 2. 完整性檢核：驗證每筆 itemId 齊全且密文非空
        ADP->>ADP: 3. 單趟 StringBuilder 依原半開區間精準回填密文／Token
        ADP-->>SVC: ProtectionGottenResult(protectedContent, provider, metadata)
    else 逾時 / 5xx / 網路中斷 / 憑證失效 / 回應缺漏
        EXT--xKMS: Timeout / 5xx / 401 / 403 / Invalid Body
        Note over KMS: 僅對連線逾時與 502/503/504 執行有限重試<br/>4xx 認證或格式錯誤立即失敗不重試
        KMS-->>ADP: 拋出 ExternalProtectionException(reason)
        alt failureMode == FAIL_CLOSED（預設推薦）
            ADP-->>SVC: 向上拋出 ExternalProtectionException → HTTP 502 / 503 / 504
        else failureMode == FALLBACK_MASK（高可用降級）
            ADP->>MSK: mask(originalContent, findings, fallbackMaskingMode)
            MSK-->>ADP: 不可逆遮罩後文本（零明文外洩）
            ADP-->>SVC: ProtectionGottenResult(maskedContent, "fallback-local-masker", { fallback: "true", reason })
        end
    end
```

---

## 3. 核心技術與安全設計

### 3.1 重疊與相鄰區間合併（防重複加密與索引錯位）
當 L1 多引擎（例如 `RE2/J` 與 `EDM`）同時命中同一敏感值（例如 `A123456789` 同時有 `TW_NATIONAL_ID` 與 `EXACT_DATA_MATCH` 兩筆 finding）時，直接逐筆送交 KMS 會造成重複加密與回填偏移。
* **合併演算法**：與 `DataMaskingEngine.mergeSpans()` 一致，先過濾越界區間並依 `startIndex` 升冪、`score` 降冪排序，凡 `next.startIndex <= current.endIndex` 皆合併為單一連續區間 `[minStart, maxEnd)`，保留區間內分數最高者之 `SensitivityType` 作為分類標籤送交 KMS。
* **空命中防呆**：若 `findings` 為空或合併後無有效區間，直接安全回傳原文且**不發起任何外部網路請求**。

### 3.2 單次批次委派協定（Batch-First HTTP REST 契約）
為避免單份文件命中 20 筆個資就觸發 20 次網路往返（RTT 放大），P2-10 採**單次批次 POST 契約**（`HTTP_GENERIC` Provider，基於 Spring Boot 4 內建 `RestClient`，無需引入額外第三方 SDK）：

#### 請求範例（DLP → 外部 KMS Gateway）
```http
POST /api/v1/kms/protect/batch HTTP/1.1
Host: kms-gateway.internal:8090
Content-Type: application/json
Authorization: Bearer <DLP_KMS_AUTH_TOKEN>
X-Trace-Id: trace-20261205-001
```
```json
{
  "traceId": "trace-20261205-001",
  "keyAlias": "dlp-pii-default",
  "protectionMode": "ENCRYPT",
  "items": [
    {
      "itemId": "0",
      "sensitivityType": "TW_NATIONAL_ID",
      "plaintext": "A123456789"
    },
    {
      "itemId": "1",
      "sensitivityType": "CREDIT_CARD",
      "plaintext": "4532-0151-1283-0366"
    }
  ]
}
```

#### 回應範例（外部 KMS Gateway → DLP）
```json
{
  "provider": "enterprise-kms-hsm",
  "keyAlias": "dlp-pii-default",
  "keyVersion": "v3",
  "items": [
    {
      "itemId": "0",
      "protectedValue": "vault:v3:9a8f12c4d7e6...",
      "keyVersion": "v3"
    },
    {
      "itemId": "1",
      "protectedValue": "vault:v3:3b2e77a1f09c...",
      "keyVersion": "v3"
    }
  ]
}
```

#### 輸出包裝模板（選配 `wrap-template`）
* 預設 `wrap-template = ""`（空字串）：直接將 `protectedValue` 原樣回填至文本原位（例如 `客戶身分證：vault:v3:9a8f12c4d7e6...`），特別適合 FPE（保留格式加密）或原生已帶前綴的 Vault Ciphertext。
* 若企業下游需要統一標記格式，可設定如 `wrap-template = "[ENC:{keyVersion}:{value}]"` 或 `"[TOK:{value}]"`，由適配器於回填前套用佔位符替換（支援 `{value}`、`{keyVersion}`、`{type}`）。

### 3.3 回應完整性與零明文防線
1. **回應嚴格完整性檢核**：
   * 外部回應不可為 `null`；`items` 不可缺少任何一個請求的 `itemId`；每筆 `protectedValue` 不可為 `null` 或空白。
   * 只要有任一筆檢核失敗，立即視為 `INVALID_KMS_RESPONSE` 並走失敗處置流程，**絕不允許「部分加密成功、其餘維持明文」的半成品文本流出**。
2. **日誌零明文原則**：
   * 客戶端、適配器與例外訊息**嚴禁記錄 `plaintext`、原文內容或完整 HTTP Request Body**。
   * 僅允許記錄 `traceId`、`provider`、`keyAlias`、`itemCount`、`httpStatus`、`elapsedMs` 與錯誤原因代碼。
3. **憑證外置化**：
   * 認證 Token／API Key 僅能透過環境變數（`DLP_KMS_AUTH_TOKEN`）注入，絕不硬編碼於 `application.yml` 或 Java 原始碼中。

### 3.4 韌性控制：逾時、有限重試與雙模式失敗策略
| 防護機制 | 預設值 | 行為與設計考量 |
| :--- | :---: | :--- |
| **連線逾時（`connect-timeout-ms`）** | `1000 ms` | 快速偵測 KMS 節點不可達，避免拖垮 API 執行緒池 |
| **讀取逾時（`read-timeout-ms`）** | `2000 ms` | 控制單次批次加密最大等待時間 |
| **有限重試（`max-retries`）** | `1`（最多嘗試 2 次） | **僅**針對網路逾時／連線異常與 HTTP `502 / 503 / 504` 重試（短退避 `100 ms`）；HTTP `400 / 401 / 403 / 404` 立即失敗不重試 |
| **失敗策略（`failure-mode`）** | **`FAIL_CLOSED`** | 嚴禁 Fail-Open（放行明文）：<br>• **`FAIL_CLOSED`（預設）**：拋出 `ExternalProtectionException`，由 `GlobalExceptionHandler` 回傳明確 `502 / 503 / 504`。<br>• **`FALLBACK_MASK`**：自動降級交由本地無金鑰 `DataMaskingEngine` 執行不可逆遮罩（預設 `FULL_REDACT`），並於 `metadata` 標註 `fallback=true` 及記錄 `WARN` 日誌。 |

### 3.5 異常分類與 HTTP 狀態碼對映（`ExternalProtectionException`）
新增應用層專屬例外 `com.dlp.application.shared.exception.ExternalProtectionException`（帶 `Reason` 列舉），於 [GlobalExceptionHandler.java](../../src/main/java/com/dlp/presentation/exception/GlobalExceptionHandler.java) 統一轉換：

| `ExternalProtectionException.Reason` | HTTP 狀態碼 | 錯誤代碼（`errorCode`） | 觸發情境 |
| :--- | :---: | :--- | :--- |
| `KMS_TIMEOUT` | **`504 Gateway Timeout`** | `DLP_KMS_TIMEOUT` | 連線或讀取超過設定逾時上限（重試後仍失敗） |
| `KMS_UNAVAILABLE` | **`503 Service Unavailable`** | `DLP_KMS_UNAVAILABLE` | 外部 KMS 連線被拒、DNS 失敗或持續回傳 `502 / 503 / 504` |
| `KMS_AUTH_FAILED` | **`502 Bad Gateway`** | `DLP_KMS_AUTH_FAILED` | 外部 KMS 回傳 `401 / 403`（Token 過期或權限不足，不對外暴露內部憑證細節） |
| `INVALID_KMS_RESPONSE` | **`502 Bad Gateway`** | `DLP_KMS_INVALID_RESPONSE` | 回應結構損毀、缺少 `itemId` 或回傳空白密文 |
| `KMS_REQUEST_REJECTED` | **`502 Bad Gateway`** | `DLP_KMS_REQUEST_REJECTED` | 外部 KMS 回傳 `400 / 404 / 422`（例如 `keyAlias` 不存在） |

> 註：當 `dlp.kms.enabled=false`（未啟用外部 KMS）卻呼叫了 `defaultAction=DELEGATE_ENCRYPT` 策略時，仍由既有 `DlpOptionalPortConfig` 的 Fail-Closed 預設 Bean 拋出 `UnsupportedOperationException` → **HTTP `501 Not Implemented` (`DLP_NOT_CONFIGURED`)**，完全相容現行行為。

---

## 4. 模組套件規劃（嚴守六角形與分層規範）

```text
src/main/java/com/dlp/
├── application/
│   ├── port/out/
│   │   └── ExternalDataProtectorPort.java               # [既有] 出站契約（完全不變）
│   └── shared/exception/
│       └── ExternalProtectionException.java             # [新增] 外部保護失敗應用層例外（含 Reason 列舉）
├── infrastructure/
│   ├── adapter/
│   │   └── ExternalDataProtectorAdapter.java            # [新增] 實作 ExternalDataProtectorPort（區間合併、回填、降級編排）
│   └── external/kms/                                    # [新增] 外部 KMS 通訊隔離模組
│       ├── package-info.java
│       ├── ExternalKmsClient.java                       # 外部 KMS 客戶端抽象介面（便於未來插拔 Vault / AWS / GCP KMS）
│       ├── KmsClientConfig.java                         # 不可變設定模型 + Fail-Fast 啟動參數檢核
│       ├── KmsFailureMode.java                          # FAIL_CLOSED / FALLBACK_MASK
│       ├── KmsProtectionMode.java                       # ENCRYPT / TOKENIZE / FPE
│       ├── KmsProtectItem.java                          # 批次單筆待保護輸入（itemId, sensitivityType, plaintext）
│       ├── KmsProtectedItem.java                        # 批次單筆保護輸出（itemId, protectedValue, keyVersion）
│       ├── KmsBatchProtectResult.java                   # 批次保護回應（provider, keyAlias, keyVersion, items）
│       └── HttpExternalKmsClient.java                   # 基於 Spring RestClient 之標準 HTTP_GENERIC 實作（逾時＋有限重試）
├── presentation/
│   └── exception/
│       └── GlobalExceptionHandler.java                  # [擴充] 攔截 ExternalProtectionException 對應 502/503/504
└── config/
    ├── properties/
    │   └── DlpKmsProperties.java                        # [新增] 綁定 dlp.kms.*（全數由 application.yml + DLP_KMS_* 管理）
    └── config/
        ├── DlpKmsConfig.java                            # [新增] @ConditionalOnProperty(dlp.kms.enabled=true) 條件註冊 KMS Client 與 Adapter
        └── DlpOptionalPortConfig.java                   # [既有] 未啟用 KMS 時自動提供 Fail-Closed (501) 預設 Bean
```

> **為什麼獨立成 `DlpKmsConfig` 搭配 `@ConditionalOnProperty(prefix = "dlp.kms", name = "enabled", havingValue = "true")`？**
> * 當企業僅使用純 L1 遮罩／阻斷、尚未建置外部 KMS 時，預設 `dlp.kms.enabled=false` 完全不註冊 HTTP Client，系統維持零外部依賴啟動，並由 `DlpOptionalPortConfig` 承接 Fail-Closed `501` 保護。
> * 一旦設定 `DLP_KMS_ENABLED=true` 與 `DLP_KMS_BASE_URL`，`DlpKmsConfig` 即自動註冊 `ExternalDataProtectorAdapter` 並覆蓋 `DlpOptionalPortConfig` 的預設 Bean（零改碼熱插拔），同時於啟動日誌印出連線目標摘要（不含 `authToken`）。

---

## 5. 外部化配置規劃（`application.yml` + `DLP_KMS_*`）

延續與 EDM 一致的設計：`DlpKmsProperties` 不硬編碼敏感憑證與環境預設值，全數集中於 [application.yml](../../src/main/resources/application.yml) 並透過環境變數覆寫：

```yaml
dlp:
  # 外部 KMS / 加密委派適配器（對接 DELEGATE_ENCRYPT 處置分支，對應 DlpKmsProperties）
  kms:
    # 是否啟用外部 KMS 委派適配器（false 時由 Fail-Closed 預設 Bean 回傳 HTTP 501；環境變數：DLP_KMS_ENABLED）
    enabled: ${DLP_KMS_ENABLED:false}
    # 外部 KMS 協定提供者類型（現行支援 HTTP_GENERIC，預留 VAULT_TRANSIT；環境變數：DLP_KMS_PROVIDER）
    provider: ${DLP_KMS_PROVIDER:HTTP_GENERIC}
    # 外部 KMS Gateway 基礎位址（enabled=true 時不可為空，例如 https://kms-gateway.internal；環境變數：DLP_KMS_BASE_URL）
    base-url: "${DLP_KMS_BASE_URL:}"
    # 批次保護端點相對路徑（環境變數：DLP_KMS_PROTECT_PATH）
    protect-path: "${DLP_KMS_PROTECT_PATH:/api/v1/kms/protect/batch}"
    # 委派加密使用之外部金鑰別名（DLP 僅傳遞別名，絕不持有金鑰；環境變數：DLP_KMS_KEY_ALIAS）
    key-alias: "${DLP_KMS_KEY_ALIAS:dlp-pii-default}"
    # 請求外部執行之保護模式：ENCRYPT（可逆加密）/ TOKENIZE（代幣化）/ FPE（保留格式加密）
    protection-mode: ${DLP_KMS_PROTECTION_MODE:ENCRYPT}
    # 認證 HTTP Header 名稱（例如 Authorization 或 X-API-Key；環境變數：DLP_KMS_AUTH_HEADER_NAME）
    auth-header-name: "${DLP_KMS_AUTH_HEADER_NAME:Authorization}"
    # 外部 KMS 認證憑證（正式環境務必由 Secret Manager 注入，嚴禁明文寫死；環境變數：DLP_KMS_AUTH_TOKEN）
    auth-token: "${DLP_KMS_AUTH_TOKEN:}"
    # HTTP 連線建立逾時（毫秒；環境變數：DLP_KMS_CONNECT_TIMEOUT_MS）
    connect-timeout-ms: ${DLP_KMS_CONNECT_TIMEOUT_MS:1000}
    # HTTP 回應讀取逾時（毫秒；環境變數：DLP_KMS_READ_TIMEOUT_MS）
    read-timeout-ms: ${DLP_KMS_READ_TIMEOUT_MS:2000}
    # 瞬斷重試次數（僅針對逾時與 502/503/504，0 表示不重試；環境變數：DLP_KMS_MAX_RETRIES）
    max-retries: ${DLP_KMS_MAX_RETRIES:1}
    # 外部 KMS 失敗處置策略：FAIL_CLOSED（預設，中斷並回傳 502/503/504）或 FALLBACK_MASK（降級本地遮罩）
    failure-mode: ${DLP_KMS_FAILURE_MODE:FAIL_CLOSED}
    # 當 failure-mode=FALLBACK_MASK 時採用之本地無金鑰遮罩模式（建議 FULL_REDACT 防長度外洩）
    fallback-masking-mode: ${DLP_KMS_FALLBACK_MASKING_MODE:FULL_REDACT}
    # 回填包裝模板（留空直接回填 KMS 密文/Token；可設如 "[ENC:{keyVersion}:{value}]"）
    wrap-template: "${DLP_KMS_WRAP_TEMPLATE:}"
```

---

## 6. 測試與驗收策略（BDD Gherkin）

不引入任何弱加密假實作，所有測試皆使用 Spring 內建 `MockRestServiceServer`（或 JDK 內建 `HttpServer`）驗證真實 HTTP 封包、逾時、重試與錯誤分支：

1. **單元測試（`ExternalDataProtectorAdapterTests`）**：
   * 單筆與多筆互不重疊區間正常批次加密回填（含中英文混排與索引精準對齊）。
   * 重疊／相鄰命中區間（如 RE2/J + EDM 同時命中同一身分證）合併為 1 筆批次項目，不重複呼叫且回填無錯位。
   * `wrap-template`（如 `[ENC:{keyVersion}:{value}]`）與原樣回填兩種格式驗證。
   * 回應缺漏 `itemId` 或回傳空白密文 → 判定 `INVALID_KMS_RESPONSE`，絕不外洩明文。
   * `FAIL_CLOSED` 模式遇異常直接拋出 `ExternalProtectionException`；`FALLBACK_MASK` 模式自動降級呼叫 `DataMaskingEngine` 並回傳 `fallback=true` 中繼資料。
2. **HTTP 客戶端測試（`HttpExternalKmsClientTests`）**：
   * 驗證 `Authorization`、`X-Trace-Id` Header 與批次 JSON Payload 正確送出。
   * 驗證首次 `503` 後自動重試一次並成功取得密文。
   * 驗證 `401 Unauthorized` 立即失敗不重試並對應 `KMS_AUTH_FAILED`。
   * 驗證讀取逾時對應 `KMS_TIMEOUT`。
3. **端對端整合測試（`InspectTextUseCaseTests` / `DlpKmsIntegrationTests`）**：
   * 建立 `defaultAction = DELEGATE_ENCRYPT` 策略，透過完整 `InspectTextUseCase` 執行掃描：
     * 分數落於 `[maskThreshold, blockThreshold)` → 觸發外部 KMS 保護，回傳 `action = DELEGATE_ENCRYPT`、替換後密文文本，且 H2 稽核表寫入去敏紀錄（零明文）。
     * 分數 `>= blockThreshold` → 仍直接 `BLOCK`（`processedContent = null`），不呼叫 KMS。
   * 驗證 `GlobalExceptionHandler` 將 `KMS_TIMEOUT` / `KMS_UNAVAILABLE` / `KMS_AUTH_FAILED` 正確轉為 HTTP `504 / 503 / 502`。

---

## 7. 未來擴充預留（不阻礙 P2-10 落地）

* **HashiCorp Vault Transit 專用適配器（`VAULT_TRANSIT`）**：只需新增 `VaultTransitKmsClient implements ExternalKmsClient`，將 `KmsProtectItem` 轉為 Vault `POST /v1/transit/encrypt/{keyAlias}` 的 Base64 `batch_input` 即可無縫接入，無需更動 `ExternalDataProtectorAdapter` 或任何應用層程式碼。
* **多策略／多機敏類型動態金鑰路由（Key Routing）**：未來於 P3 規則動態化後，可依 `SensitivityType` 映射不同 `keyAlias`（例如 `CREDIT_CARD → kms-pci-key`、`TW_NATIONAL_ID → kms-pii-key`）。

---

## 8. 實作前待確認設計決策

開始實作 P2-10 程式碼前，請確認以下兩項細節：
1. **`FAIL_CLOSED` 失敗時是否補記稽核紀錄？**
   * **選項 A（建議）**：`ExternalProtectionException` 直接由 `applyDisposition` 拋出（HTTP `502/503/504`），不寫入正常 `DELEGATE_ENCRYPT` 成功稽核，避免稽核表誤以為該次加密已成功完成；異常由應用日誌／APM 告警追蹤。
   * **選項 B**：在 `InspectionCommandService` 捕獲 `ExternalProtectionException` 時，先補寫一筆 `BLOCK` 稽核紀錄再重新拋出（或直接回傳 `BLOCK`）。
2. **P2-10 首波 Provider 範圍**：
   * **選項 A（建議）**：先落地通用 **`HTTP_GENERIC`**（Batch JSON REST API，相容自建企業 KMS／API Gateway）並預留 `ExternalKmsClient` 介面。
   * **選項 B**：同步在 P2-10 一併實作 **`VAULT_TRANSIT`**（HashiCorp Vault Transit Secrets Engine）客戶端。
