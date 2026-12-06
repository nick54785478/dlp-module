# dlp-module — 地端敏感資料外洩防護技術模組

[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://adoptium.net/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.0-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![Build](https://img.shields.io/badge/Build-Maven%20Wrapper-blue.svg)](./mvnw)
[![Architecture](https://img.shields.io/badge/Architecture-Hexagonal%20%2F%20Ports%20%26%20Adapters-informational.svg)](./doc/02-architecture/outbound-ports.md)

`dlp-module` 是一套可完全於地端／內網執行的 **Data Loss Prevention（DLP）敏感資料外洩防護技術模組**，專注於台灣常見個資、企業統編、金融卡號、開發憑證、企業敏感詞彙與多格式文件（TXT / CSV / HTML / PDF / ZIP）的**低延遲偵測、防誤報計分、無金鑰不可逆去敏遮罩與零明文稽核**。

---

## 核心特色與架構原則

* **防誤報三段式計分管線（Zero-ReDoS）**
  1. **階段一（格式初篩）**：以 Google RE2/J 線性時間自動機比對 12 類內建結構化規則，杜絕正則回溯癱瘓風險。
  2. **階段二（確定性演算法校驗）**：針對候選命中執行台灣身分證／新舊居留證權重檢核、財政部 2023 新制統一編號檢核、信用卡 Luhn、RFC 1918 私有 IPv4 與 API Key／JWT Shannon 資訊熵門檻；**驗證失敗即一票否決淘汰**。
  3. **階段三（上下文視窗加權）**：掃描命中前後 ±32 字元關聯語境詞彙，三位四捨五入並封頂於 `1.0`。
  4. **階段四（風險彙整與四段決策）**：跨引擎命中匯流後**決策擇最高分（`max`）、明細／遮罩／稽核取聯集全保留**，依策略遞增門檻（`auditThreshold <= maskThreshold <= blockThreshold`）決定 `ALLOW`、`AUDIT`、`MASK`、`DELEGATE_ENCRYPT` 或 `BLOCK`。
* **L1 多關鍵字敏感詞典（Aho-Corasick + DB 無鎖熱重載）**
  * 以單趟線性自動機（`O(N + M + Z)`）支援企業機密等級標記與專案代號偵測（`CUSTOM_KEYWORD`），持久化於 `dlp_dictionary_keyword`（啟動冪等預載 10 個內建詞），並支援透過 `/api/v1/dlp/dictionary-keywords` 免重啟新增／停用／刪除與 `AtomicReference` 無鎖 `Trie` 熱重載。
* **多格式檔案 DLP 與安全邊界防護（Apache Tika 4.2.0）**
  * 採 **Magic Bytes 優先辨識**真實 MIME 類型，徹底防範將 ZIP／PDF／文字檔偽裝為 `.jpg`、`.png` 繞過檢查；內建單檔體積、抽字數、ZIP 遞迴深度、條目總數、解壓總體積與膨脹比率（ZIP Bomb）即時攔截。
* **嚴守 DLP 與 KMS 職責邊界**
  * DLP 模組專責偵測、評分、**無金鑰不可逆遮罩**（部分遮罩 `PARTIAL_MASK`、全遮蔽 `FULL_REDACT`、SHA-256 單向雜湊 `ONE_WAY_HASH`）與稽核。
  * 可逆加解密與金鑰生命週期委派外部 KMS／加密服務（透過 `ExternalDataProtectorPort`，未掛接時採 Fail-Closed 拒絕放行明文）。
* **零明文稽核設計（Zero-Plaintext Audit）**
  * 僅針對非放行事件寫入稽核主檔與明細表，命中證據於偵測當下即轉為去敏片段（如 `TW_NATIONAL_ID:A12****789`、`CUSTOM_KEYWORD:***`、`PRIVATE_KEY:[REDACTED]`），資料庫與日誌皆不留存原始敏感明文。
* **六角形架構（Ports & Adapters）與 CQRS 分離**
  * `application/` 定義 6 個 Inbound UseCase 與 10 個技術無關之 Outbound Port；`infrastructure/` 收斂為 `adapter/`、`engine/`、`persistence/` 三大清晰區塊；`presentation/` 透過 Assembler 隔離外部請求／回應載體。

---

## 內建偵測能力（12 類結構化規則 + 敏感詞典）

| 類別 | 支援項目 | 校驗／比對方式 |
| :--- | :--- | :--- |
| **台灣身分與企業識別** | `TW_NATIONAL_ID`（身分證）、`TW_RESIDENT_CERTIFICATE`（新舊居留證）、`TW_UNIFIED_BUSINESS_NO`（統一編號） | 縣市權重檢核、2023 財政部新制 `mod 5` |
| **聯絡與金融資訊** | `TW_MOBILE_PHONE`、`TW_LANDLINE_PHONE`、`EMAIL`、`CREDIT_CARD` | 信用卡 Luhn 演算法與全同號排除 |
| **基礎設施與開發憑證** | `INTERNAL_IP`、`API_KEY`、`JWT_TOKEN`、`PRIVATE_KEY`、`CONNECTION_STRING` | RFC 1918 / 127 網段、Shannon 資訊熵（`>= 3.2` / `>= 3.5`） |
| **企業機密敏感詞典** | `CUSTOM_KEYWORD`（預設一般詞 `0.75`：僅供內部使用／CONFIDENTIAL 等；極機密詞 `0.95`：極機密／TOP SECRET 等） | Aho-Corasick 單趟自動機（不分大小寫＋最長不重疊匹配） |
| **企業精準名單（EDM）** | `EXACT_DATA_MATCH`（VIP 客戶身分證、Email、企業專屬編號、選配中文姓名，預設 `0.95`） | Guava `BloomFilter` + Salted SHA-256 + 選配精準確認（零明文、NFKC 防變形） |

---

## 技術棧

| 領域 | 技術選型 |
| :--- | :--- |
| **核心執行環境** | Java 21、Spring Boot `4.1.0`、Maven Wrapper (`3.9.10`) |
| **L1 偵測與檔案解析（已落地）** | Google RE2/J `1.9`、Aho-Corasick `0.6.3`（詞典）、Guava `33.8.0`（EDM `BloomFilter` + Salted SHA-256）、Apache Tika `4.2.0`（Magic Bytes + ZIP Bomb 防護） |
| **持久化與本機檢視** | Spring Data JPA、H2 In-Memory DB、H2 Console |
| **API 文件與驗證** | SpringDoc OpenAPI 3 (`3.2.1`) / Swagger UI、Jakarta Validation |
| **進階擴充依賴（P2-10～P4 規劃）** | 外部 KMS 委派整合、動態正則規則庫、ONNX Runtime / DJL（本地 NER）、Spring AI Ollama（本地語意覆核） |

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
| `POST /api/v1/dlp/inspections/document` | 執行文件檔案上傳掃描（Magic Bytes 真實 MIME 辨識、ZIP Bomb 防護與分層偵測） |
| `POST /api/v1/dlp/policies` | 建立新的 DLP 防護策略 |
| `PUT /api/v1/dlp/policies/{policyId}` | 更新既有防護策略之啟用狀態、偵測分類與門檻 |
| `GET /api/v1/dlp/policies/{policyId}` | 查詢單一防護策略明細 |
| `GET /api/v1/dlp/policies?enabledOnly=&keyword=` | 依啟用狀態與關鍵字檢索防護策略清單 |
| `PUT /api/v1/dlp/policies/{policyId}/rules/{sensitivityType}` | 冪等新增或更新策略級規則覆寫（三段評分、上下文關鍵字或單項停用，即時生效） |
| `GET /api/v1/dlp/policies/{policyId}/rules` | 查詢指定防護策略下所有規則覆寫明細 |
| `DELETE /api/v1/dlp/policies/{policyId}/rules/{sensitivityType}` | 移除策略級規則覆寫並立即恢復沿用全域預設規則 |
| `POST /api/v1/dlp/pattern-rules` | 新增自訂 L1 正則規則（RE2/J 預檢＋零停機熱重載） |
| `PUT /api/v1/dlp/pattern-rules/{ruleId}` | 更新或停用既有 L1 正則規則並即時刷新引擎快照 |
| `GET /api/v1/dlp/pattern-rules/{ruleId}` | 查詢單筆 L1 正則規則明細 |
| `GET /api/v1/dlp/pattern-rules?enabledOnly=&region=&sensitivityType=&keyword=` | 依啟用狀態、區域、機敏大類與關鍵字檢索正則規則庫 |
| `GET /api/v1/dlp/pattern-rules/validators` | 動態查詢系統已註冊之開放式驗證器（含參數化通用引擎與外掛策略） |
| `POST /api/v1/dlp/dictionary-keywords` | 新增自訂 L1 敏感詞彙並無鎖重建 Aho-Corasick `Trie` 熱重載 |
| `PUT /api/v1/dlp/dictionary-keywords/{keywordId}` | 更新或停用既有敏感詞彙（含內建詞調分／停用）並立即熱重載 |
| `GET /api/v1/dlp/dictionary-keywords/{keywordId}` | 查詢單筆敏感詞彙明細 |
| `GET /api/v1/dlp/dictionary-keywords?enabledOnly=&category=&keyword=` | 依啟用狀態、業務分類與關鍵字檢索敏感詞典清單 |
| `DELETE /api/v1/dlp/dictionary-keywords/{keywordId}` | 刪除自訂敏感詞彙並熱重載（系統內建詞禁止硬刪除） |
| `GET /api/v1/dlp/audits?traceId=&policyId=&channel=&action=&sensitivityType=&from=&to=&page=&size=` | 分頁與多條件檢索去敏掃描稽核主檔紀錄（依時間由新至舊，零明文） |
| `GET /api/v1/dlp/audits/{inspectionId}` | 查詢單筆去敏掃描稽核完整詳情與已遮罩命中明細 |
| `GET /api/v1/dlp/audits/statistics?policyId=&channel=&from=&to=` | 查詢多維度去敏稽核統計摘要（處置動作、管道、機敏分類與偵測器分佈） |

### 快速掃描測試範例

```bash
# 1. 純文字掃描
curl -X POST http://localhost:8080/api/v1/dlp/inspections/text \
  -H "Content-Type: application/json" \
  -d '{
    "content": "客戶身分證字號：A123456789，統編 24536806",
    "channel": "TEXT",
    "traceId": "demo-001"
  }'

# 2. 檔案上傳掃描（以偽裝為 .jpg 的 ZIP 範本檔驗證 Magic Bytes 識破與阻斷）
curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=demo-doc-001" \
  -F "file=@doc/04-testing/templates/08-fake-extension-zip.jpg"
```

更多完整情境、PowerShell 批次腳本與 11 份現成測試範本檔請見 [API 測試指南](./doc/04-testing/api-testing-guide.md)、[敏感詞典測試指南](./doc/04-testing/dictionary-testing-guide.md) 與 [檔案 DLP 測試指南](./doc/04-testing/document-testing-guide.md)。

---

## 專案目錄結構

```text
dlp-module/
├── doc/                                   # 專案總覽、架構設計、機制維護手冊、測試指南與 11 份測試範本 (04-testing/templates/)
├── src/main/java/com/dlp/
│   ├── application/                       # UseCase (port/in)、Outbound Port (port/out)、Service、Assembler、VO/DTO/Command/Query
│   ├── infrastructure/
│   │   ├── adapter/                       # Outbound Port 適配器匯聚點（Policy / Audit / Masker / Pattern / Dictionary / Edm / Extractor）
│   │   ├── engine/                        # 本機核心技術引擎（detection/{pattern, dictionary, edm}、extraction、masking、shared）
│   │   └── persistence/                   # 充血持久化 Entity 與 JPA Repository（policy / rule / patternrule / dictionary / audit / finding / converter）
│   ├── presentation/                      # REST Controller、Request/Response Resource、Assembler 與全域例外處理
│   └── config/                            # Spring Bean 組裝（config/）、外部化屬性（properties/）與示範資料初始化（init/）
└── src/test/java/com/dlp/                 # 62 項 UseCase、引擎、策略覆寫、詞典熱重載、稽核查詢統計、開放式驗證器與 MockMvc REST API 測試
```

---

## 實作進度概覽

* **P0 — MVP 純文字掃描閉環**：✅ 已完成（L1 12 類結構化規則、三段防誤報計分、無金鑰遮罩、零明文稽核、策略 CRUD、REST API、OpenAPI 3）
* **P1 — 詞典、多格式檔案掃描與表現層**：✅ 已完成（Aho-Corasick 敏感詞典 `DictionaryDetectorAdapter`、Apache Tika 4.2.0 Magic Bytes 擷取與 ZIP Bomb 防護、`InspectDocumentUseCase`、檔案上傳 REST API 與 11 份測試範本；**35 / 35 測試全數通過**）
* **P2 — 企業精準名單與外部 KMS 邊界**：✅ 階段完成（✅ `P2-9` Guava EDM 精準名單比對已完成，L1 三大引擎全數到位；⏸️ `P2-10` 外部 KMS 委派已保留 `ExternalDataProtectorPort` 介面、Fail-Closed 501 護欄與設計書，待對接實體 KMS 時按需接入）
* **P3 — 規則動態化與資安治理閉環**：✅ 已完成（✅ `P3-11` `PatternRuleEntity` + 開放式 `PatternValidatorStrategy` 參數化驗證器與無鎖熱重載；✅ `P3-12` `PolicyRuleEntity` 策略級覆寫接入管線與 `DictionaryKeywordEntity` 詞典資料庫無鎖熱重載；✅ `P3-13` 去敏稽核紀錄分頁檢索、單筆詳情與多維度統計 API；**62 / 62 測試全數通過**）
* **P4 — L2 本機 AI 進階辨識（選配）**：⬜ 規劃中（ONNX / DJL 本機 NER、Spring AI Ollama 本機語意覆核）

完整階段規劃請參閱 [功能實作優先序與落地路線圖](./doc/01-overview/implementation-roadmap.md)。

---

## 文件導覽

完整文件目錄與角色閱讀路徑請見 **[doc/README.md](./doc/README.md)**：

* **專案總覽**：[系統架構與技術棧](./doc/01-overview/dlp-architecture-and-tech-stack.md) ｜ [實作路線圖](./doc/01-overview/implementation-roadmap.md) ｜ [產品與技術 Backlog](./doc/01-overview/backlog.md)
* **架構與資料設計**：[Outbound Ports 契約](./doc/02-architecture/outbound-ports.md) ｜ [持久化 Entity 設計](./doc/02-architecture/persistence-entity-design.md) ｜ [企業精準名單比對設計（P2-9 EDM）](./doc/02-architecture/exact-data-match-design.md) ｜ [外部 KMS 委派整合設計（P2-10）](./doc/02-architecture/external-kms-delegation-design.md) ｜ [可自訂正則規則庫設計（P3-11）](./doc/02-architecture/custom-pattern-rule-design.md) ｜ [策略覆寫與詞典資料庫化設計（P3-12）](./doc/02-architecture/policy-override-and-dictionary-db-design.md)
* **偵測與計分維護手冊**：[純文字掃描機制總覽](./doc/03-mechanism/text-inspection-mechanism-maintenance.md) ｜ [敏感詞典（Aho-Corasick）](./doc/03-mechanism/dictionary-detection-mechanism.md) ｜ [企業精準名單（EDM）](./doc/03-mechanism/edm-detection-mechanism.md) ｜ [階段一](./doc/03-mechanism/scoring/stage-1-format-screening.md) ｜ [階段二](./doc/03-mechanism/scoring/stage-2-algorithmic-validation.md) ｜ [階段三](./doc/03-mechanism/scoring/stage-3-context-window-scoring.md) ｜ [階段四](./doc/03-mechanism/scoring/stage-4-aggregation-and-disposition.md)
* **測試指南**：[本機啟動與 API 測試指南](./doc/04-testing/api-testing-guide.md) ｜ [敏感詞典專項測試指南](./doc/04-testing/dictionary-testing-guide.md) ｜ [檔案 DLP 專項測試指南](./doc/04-testing/document-testing-guide.md) ｜ [EDM 精準名單測試指南](./doc/04-testing/edm-testing-guide.md) ｜ [策略覆寫與詞典熱重載測試指南（P3-12）](./doc/04-testing/policy-override-and-dictionary-db-testing-guide.md) ｜ [去敏稽核查詢與統計測試指南（P3-13）](./doc/04-testing/audit-query-testing-guide.md) ｜ [檔案測試範本集](./doc/04-testing/templates/README.md)
