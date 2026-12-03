# dlp-module — 地端敏感資料外洩防護技術模組

[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://adoptium.net/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.0-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![Build](https://img.shields.io/badge/Build-Maven%20Wrapper-blue.svg)](./mvnw)
[![Architecture](https://img.shields.io/badge/Architecture-Hexagonal%20%2F%20Ports%20%26%20Adapters-informational.svg)](./doc/02-architecture/outbound-ports.md)

`dlp-module` 是一套可完全於地端／內網執行的 **Data Loss Prevention（DLP）敏感資料外洩防護技術模組**，專注於台灣常見個資、企業統編、金融卡號與開發憑證的**低延遲偵測、防誤報計分、無金鑰不可逆去敏遮罩與零明文稽核**。

---

## 核心特色與架構原則

* **防誤報三段式計分管線（Zero-ReDoS）**
  1. **階段一（格式初篩）**：以 Google RE2/J 線性時間自動機比對 12 類內建結構化規則，杜絕正則回溯癱瘓風險。
  2. **階段二（確定性演算法校驗）**：針對候選命中執行台灣身分證／新舊居留證權重檢核、財政部 2023 新制統一編號檢核、信用卡 Luhn、RFC 1918 私有 IPv4 與 API Key／JWT Shannon 資訊熵門檻；**驗證失敗即一票否決淘汰**。
  3. **階段三（上下文視窗加權）**：掃描命中前後 ±32 字元關聯語境詞彙，三位四捨五入並封頂於 `1.0`。
  4. **階段四（風險彙整與四段決策）**：依策略遞增門檻（`auditThreshold <= maskThreshold <= blockThreshold`）決定 `ALLOW`、`AUDIT`、`MASK`、`DELEGATE_ENCRYPT` 或 `BLOCK`。
* **嚴守 DLP 與 KMS 職責邊界**
  * DLP 模組專責偵測、評分、**無金鑰不可逆遮罩**（部分遮罩 `PARTIAL_MASK`、全遮蔽 `FULL_REDACT`、SHA-256 單向雜湊 `ONE_WAY_HASH`）與稽核。
  * 可逆加解密與金鑰生命週期委派外部 KMS／加密服務（透過 `ExternalDataProtectorPort`，未掛接時採 Fail-Closed 拒絕放行明文）。
* **零明文稽核設計（Zero-Plaintext Audit）**
  * 僅針對非放行事件寫入稽核主檔與明細表，命中證據於偵測當下即轉為去敏片段（如 `TW_NATIONAL_ID:A12****789`、`PRIVATE_KEY:[REDACTED]`），資料庫與日誌皆不留存原始敏感明文。
* **六角形架構（Ports & Adapters）與 CQRS 分離**
  * `application/` 定義 6 個 Inbound UseCase 與 10 個技術無關之 Outbound Port；`infrastructure/` 採充血持久化 Entity 與獨立 Adapter 實作；`presentation/` 透過 Assembler 隔離外部請求／回應載體。

---

## 內建 12 類結構化機敏偵測

| 類別 | 支援項目 | 第二段校驗方式 |
| :--- | :--- | :--- |
| **台灣身分與企業識別** | `TW_NATIONAL_ID`（身分證）、`TW_RESIDENT_CERTIFICATE`（新舊居留證）、`TW_UNIFIED_BUSINESS_NO`（統一編號） | 縣市權重檢核、2023 財政部新制 `mod 5` |
| **聯絡與金融資訊** | `TW_MOBILE_PHONE`、`TW_LANDLINE_PHONE`、`EMAIL`、`CREDIT_CARD` | 信用卡 Luhn 演算法與全同號排除 |
| **基礎設施與開發憑證** | `INTERNAL_IP`、`API_KEY`、`JWT_TOKEN`、`PRIVATE_KEY`、`CONNECTION_STRING` | RFC 1918 / 127 網段、Shannon 資訊熵（`>= 3.2` / `>= 3.5`） |

---

## 技術棧

| 領域 | 技術選型 |
| :--- | :--- |
| **核心執行環境** | Java 21、Spring Boot `4.1.0`、Maven Wrapper (`3.9.10`) |
| **L1 結構化偵測（已落地）** | Google RE2/J `1.9`、自研確定性校驗器與 Shannon 資訊熵過濾 |
| **持久化與本機檢視** | Spring Data JPA、H2 In-Memory DB、H2 Console |
| **API 文件與驗證** | SpringDoc OpenAPI 3 (`3.2.1`) / Swagger UI、Jakarta Validation |
| **進階擴充依賴（P1–P3 規劃）** | Aho-Corasick（詞典）、Guava（EDM）、Apache Tika `4.2.0`（檔案解析）、ONNX Runtime / DJL（本地 NER）、Spring AI Ollama（本地語意覆核） |

---

## 快速開始

### 1. 執行單元與整合測試

```bash
# Windows (PowerShell)
.\mvnw.cmd clean test

# macOS / Linux
./mvnw clean test
```

### 2. 本機啟動模組

```bash
# Windows (PowerShell)
.\mvnw.cmd spring-boot:run

# macOS / Linux
./mvnw spring-boot:run
```

啟動後即可透過以下本機入口測試與觀察（預設埠 `8080`）：

* **Swagger UI**：`http://localhost:8080/swagger-ui.html`
* **OpenAPI 3 JSON**：`http://localhost:8080/v3/api-docs`
* **H2 Console**：`http://localhost:8080/h2-console`（JDBC URL：`jdbc:h2:mem:testdb`，Username：`sa`，Password 留空）
* **Health Check**：`http://localhost:8080/actuator/health`

### 3. 系統預載三套示範策略

啟動時自動以冪等方式初始化以下三套策略供情境測試：

| 策略 ID | 風險門檻（`audit / mask / block`） | 遮罩模式 | 適用情境 |
| :--- | :---: | :---: | :--- |
| `policy-default-tw` *(預設)* | `0.40 / 0.70 / 0.90` | `PARTIAL_MASK` | 一般業務標準台灣個資與憑證防護 |
| `policy-ai-strict` | `0.30 / 0.50 / 0.75` | `FULL_REDACT` | AI 對話提示詞閘道嚴格防護 |
| `policy-internal-audit` | `0.40 / 0.85 / 1.00` | `ONE_WAY_HASH` | 內網導入觀察期低干擾稽核 |

---

## REST API 端點一覽

| 方法與路徑 | 用途 |
| :--- | :--- |
| `POST /api/v1/dlp/inspections/text` | 執行純文字機敏資料分層掃描、處置與去敏稽核 |
| `POST /api/v1/dlp/policies` | 建立新的 DLP 防護策略 |
| `PUT /api/v1/dlp/policies/{policyId}` | 更新既有防護策略之啟用狀態、偵測分類與門檻 |
| `GET /api/v1/dlp/policies/{policyId}` | 查詢單一防護策略明細 |
| `GET /api/v1/dlp/policies?enabledOnly=&keyword=` | 依啟用狀態與關鍵字檢索防護策略清單 |

### 快速掃描測試範例

```bash
curl -X POST http://localhost:8080/api/v1/dlp/inspections/text \
  -H "Content-Type: application/json" \
  -d '{
    "content": "客戶身分證字號：A123456789，統編 24536806",
    "channel": "TEXT",
    "traceId": "demo-001"
  }'
```

更多完整情境與 PowerShell / cURL 腳本請見 [API 測試指南](./doc/04-testing/api-testing-guide.md)。

---

## 專案目錄結構

```text
dlp-module/
├── doc/                              # 專案總覽、架構設計、計分維護手冊與測試指南
├── src/main/java/com/dlp/
│   ├── application/                  # UseCase (port/in)、Outbound Port (port/out)、Service、Assembler、VO/DTO/Command/Query
│   ├── infrastructure/               # RE2/J 偵測引擎、無金鑰遮罩引擎、持久化充血 Entity 與 Outbound Adapter
│   ├── presentation/                 # REST Controller、Request/Response Resource、Assembler 與全域例外處理
│   └── config/                       # 預設策略、選配 Port No-op 註冊、OpenAPI 設定與示範資料初始化
└── src/test/java/com/dlp/            # UseCase、引擎、JPA 持久化與 REST API 自動化測試
```

---

## 實作進度概覽

* **P0 — MVP 純文字掃描閉環**：✅ 已完成（L1 12 類結構化規則、三段防誤報計分、無金鑰遮罩、零明文稽核、策略 CRUD、REST API、OpenAPI 3 與自動化測試全數通過）
* **P1 — 詞典、精準名單與多格式檔案掃描**：⬜ 規劃中（Aho-Corasick 敏感詞典、Apache Tika 檔案內容擷取與 `InspectDocumentUseCase`、Guava EDM 精準名單）
* **P2 / P3 — 本機 AI 辨識與進階整合**：⬜ 規劃中（ONNX / DJL 本機 NER、Spring AI Ollama 本機語意覆核、外部 KMS 委派加密示範 Adapter）

完整階段規劃請參閱 [功能實作優先序與落地路線圖](./doc/01-overview/implementation-roadmap.md)。

---

## 文件導覽

完整文件目錄與角色閱讀路徑請見 **[doc/README.md](./doc/README.md)**：

* **專案總覽**：[系統架構與技術棧](./doc/01-overview/dlp-architecture-and-tech-stack.md) ｜ [實作路線圖](./doc/01-overview/implementation-roadmap.md)
* **架構與資料設計**：[Outbound Ports 契約](./doc/02-architecture/outbound-ports.md) ｜ [持久化 Entity 設計](./doc/02-architecture/persistence-entity-design.md)
* **偵測與計分維護手冊**：[純文字掃描機制總覽](./doc/03-mechanism/text-inspection-mechanism-maintenance.md) ｜ [階段一](./doc/03-mechanism/scoring/stage-1-format-screening.md) ｜ [階段二](./doc/03-mechanism/scoring/stage-2-algorithmic-validation.md) ｜ [階段三](./doc/03-mechanism/scoring/stage-3-context-window-scoring.md) ｜ [階段四](./doc/03-mechanism/scoring/stage-4-aggregation-and-disposition.md)
* **測試指南**：[本機啟動與 API 測試指南](./doc/04-testing/api-testing-guide.md)
