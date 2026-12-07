# dlp-module — 地端敏感資料外洩防護技術模組

[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://adoptium.net/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.0-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![Build](https://img.shields.io/badge/Build-Maven%20Wrapper-blue.svg)](./mvnw)
[![Architecture](https://img.shields.io/badge/Architecture-Hexagonal%20%2F%20CQRS-informational.svg)](./doc/02-architecture/outbound-ports.md)
[![AI Ready](https://img.shields.io/badge/L2%20Local%20AI-ONNX%20NER%20%2B%20Ollama-blueviolet.svg)](./doc/02-architecture/l2-local-ai-detection-design.md)

## 專案用途

`dlp-module` 是一套可完全於**企業地端／內網離線執行**的 **Data Loss Prevention（DLP）敏感資料外洩防護技術模組**，定位為企業內部系統、API 閘道、檔案傳輸管道與生成式 AI 對話閘道（AI Prompt Gateway）之間的共用資安防護核心。

本模組協助企業在資料離開受控邊界前，自動完成**機敏資料辨識、防誤報風險計分、即時處置（放行／告警／去敏遮罩／委派加密／阻斷）與零明文合規稽核**，同時兼顧高吞吐低延遲與資料不出內網的隱私要求。

---

## 核心設計原則

* **雙層分級防禦（L1 確定性快速掃描 ＋ L2 本地 AI 深度辨識）**：第一層（L1）於毫秒內以確定性演算法攔截結構化個資、憑證、詞庫與精準名單；僅在需要且尚未達阻斷門檻時，才按需進入第二層（L2）本地 AI 辨識，確保效能與準確度平衡。
* **嚴守 DLP 與 KMS 職責邊界**：本模組專注偵測、評分、**無金鑰不可逆遮罩**（部分遮罩／全遮蔽／單向雜湊）與去敏稽核；可逆加解密與金鑰託管統一透過 `ExternalDataProtectorPort` 委派外部 KMS（未掛接時採 Fail-Closed 拒絕放行明文）。
* **零明文合規設計**：資料庫稽核紀錄、命中證據片段與系統日誌皆不留存原始機敏明文；精準名單（EDM）亦僅保存加鹽單向雜湊指紋。
* **六角形架構（Ports & Adapters）與無鎖熱重載**：應用層與基礎設施層徹底解耦，規則庫、敏感詞典與策略覆寫皆支援執行期無鎖快照熱更新，不中斷線上掃描。

---

## 核心能力全景

| 能力面向 | 涵蓋範圍與核心機制 | 詳細設計與手冊 |
| :--- | :--- | :--- |
| **L1 結構化規則與防誤報評分** | 12 類台灣個資／統編／金融卡／憑證內建規則、三段式防誤報計分（格式初篩 → 演算法校驗／資訊熵 → 上下文視窗）、開放式可插拔驗證器與資料庫規則熱重載 | [計分維護手冊](./doc/03-mechanism/text-inspection-mechanism-maintenance.md) ｜ [自訂規則庫設計](./doc/02-architecture/custom-pattern-rule-design.md) |
| **L1 敏感詞典（Dictionary）** | 單趟線性多關鍵字比對（機密標記、專案代號），持久化於資料庫並支援零停機無鎖 `Trie` 熱重載 | [詞典運作手冊](./doc/03-mechanism/dictionary-detection-mechanism.md) ｜ [策略覆寫與詞典設計](./doc/02-architecture/policy-override-and-dictionary-db-design.md) |
| **L1 企業精準名單（EDM）** | 針對 VIP 客戶個資、專屬編號與選配中文姓名進行零明文比對，內建 NFKC／大小寫／分隔符防變形正規化與雙階段 0% 假陽性確認 | [EDM 架構設計](./doc/02-architecture/exact-data-match-design.md) ｜ [EDM 維護手冊](./doc/03-mechanism/edm-detection-mechanism.md) |
| **多格式檔案 DLP 與安全邊界** | Magic Bytes 真實 MIME 辨識（識破假副檔名繞過）、TXT／CSV／HTML／PDF／Office／ZIP 抽字，內建大檔、遞迴深度與 ZIP Bomb 攔截 | [檔案 DLP 測試指南](./doc/04-testing/document-testing-guide.md) ｜ [測試範本集](./doc/04-testing/templates/README.md) |
| **L2 地端 AI 進階辨識（選配）** | JVM 內嵌 ONNX NER（辨識非結構化人名／地址／機構）＋ 本機 Ollama 小型語言模型語意風險複檢（合約／原始碼／財報／戰略機密） | [L2 本地 AI 架構設計](./doc/02-architecture/l2-local-ai-detection-design.md) ｜ [Docker Compose 編排](./docker-compose/README.md) |
| **策略治理、處置與零明文稽核** | 多策略獨立風險門檻、策略級規則覆寫、外部 KMS 委派契約、去敏稽核分頁檢索與多維度風險統計 API | [持久化設計](./doc/02-architecture/persistence-entity-design.md) ｜ [外部 KMS 設計](./doc/02-architecture/external-kms-delegation-design.md) |

---

## 高度可配置化設計（Function Configurable）

本模組以**免修改程式碼、免重新發版即可彈性調校**為設計目標，從偵測演算法、風險權重到 AI 開關皆支援執行期或外部化組態控制：

* **多策略風險門檻配置（`Policy`）**：依不同管道與業務情境（一般 API、AI 對話閘道、導入觀察期）獨立配置啟用偵測分類、三段處置門檻（`audit / mask / block`）、預設處置動作與無金鑰遮罩模式。
* **策略級計分權重與關鍵字覆寫（`PolicyRule`）**：可針對單一策略個別微調各機敏分類之三段權重（基礎分／演算法加權／上下文加權）、替換專屬上下文關鍵字或單項停用，不影響全域規則與其他策略。
* **參數化正則規則與開放式驗證器（`PatternRule` + `PatternValidatorStrategy`）**：透過 API 動態擴充跨國個資或多雲金鑰規則，並以 `validatorType` 搭配 JSON `validatorConfig` 驅動通用驗證引擎（加權模數、IBAN Mod-97、CIDR、Shannon 資訊熵、Luhn），亦支援宿主專案以 Spring Bean 外掛客製驗證邏輯，異動後無鎖熱重載即刻生效。
* **敏感詞典與精準名單動態調整（`Dictionary` / `EDM`）**：敏感詞庫與 EDM 精準名單指紋庫皆支援 DB 持久化、REST API 免重啟管理（單筆／批次匯入）與無鎖快照熱重載；EDM 嚴守零明文僅存 64 碼加鹽指紋，鹽值獨立由環境變數注入。
* **能力模組與外部適配器條件式裝配**：檔案安全邊界、L2 本地 AI 雙層開關（`dlp.ai.enabled` ＋子開關）、失敗降級策略（`DEGRADE_SKIP`／`FAIL_CLOSED_BLOCK`）與外部 KMS 委派埠皆可透過設定檔或注入自訂 Adapter 按需裁剪與替換。

> 各項可配置欄位規格與操作範例詳見 [自訂正則規則庫設計](./doc/02-architecture/custom-pattern-rule-design.md)、[策略覆寫與詞典設計](./doc/02-architecture/policy-override-and-dictionary-db-design.md) 與 [持久化資料表設計](./doc/02-architecture/persistence-entity-design.md)。

---

## AI 擴充能力（L2 Local AI）

面對規則引擎難以覆蓋的**非結構化實體**與**隱性語意機密**，`dlp-module` 提供兩套完全於**地端／內網運行、資料不外流至公有雲**的選配 AI 辨識擴充，並具備完善的安全護欄：

1. **JVM 內嵌本地 NER（ONNX Runtime + DJL Tokenizers）**
   * 直接於 Spring Boot 同一個 JVM 行程內載入標準 BIO／BIOES Token Classification `.onnx` 模型以 CPU 推論，**無需額外 Python 服務或外部推論中間件**。
   * 支援長文本滑動視窗與跨視窗去重，精準定位中文人名（`PERSON_NAME`）、地址（`ADDRESS`）與機構名（`ORGANIZATION`），缺檔時可設定 `FALLBACK_NOOP` 或 `FAIL_FAST`。
2. **本地 Ollama 語意風險複檢（Local LLM Semantic Review）**
   * 透過內網 Ollama 呼叫輕量本地模型（預設 `qwen2.5:3b`），強制結構化 JSON 輸出以識別商業合約、專有演算法原始碼、未公開財報與戰略規劃等語意機密（`SEMANTIC_CONFIDENTIAL`）。
   * 內建**動態隨機邊界標籤防 Prompt Injection 隔離**、**L1 達阻斷門檻自動短路**、**精簡零明文證據遮罩**，以及服務異常／逾時時的 **`DEGRADE_SKIP`（安全降級）**／**`FAIL_CLOSED_BLOCK`（高安全阻斷）** 雙策略。
3. **雙層開關與零風險出廠預設**
   * 由總開關 `dlp.ai.enabled`（預設 `false`）搭配子開關 `dlp.ner.enabled`、`dlp.semantic.enabled` 雙重控管；總開關關閉時完全不載入 ONNX 原生函式庫、不建立 Ollama 客戶端，維持純 L1 輕量運行。
   * 本機開發可透過 `ai` Profile（[application-ai.yml](./src/main/resources/application-ai.yml)）與 [docker-compose/](./docker-compose/README.md) 一鍵拉起 Ollama 中間件或離線匯出 ONNX NER 模型。

> 詳細實作規格、降級策略與本機／IDE 實測步驟請參閱 [L2 本地 AI 進階辨識設計](./doc/02-architecture/l2-local-ai-detection-design.md)、[ONNX NER 測試指南](./doc/04-testing/l2-ner-testing-guide.md) 與 [Ollama 語意複檢測試指南](./doc/04-testing/l2-semantic-testing-guide.md)。

---

## 核心技術棧與框架

| 技術領域 | 採用框架與函式庫 | 角色與用途 |
| :--- | :--- | :--- |
| **應用框架與語言** | **Java 21**、**Spring Boot `4.1.0`**、Maven Wrapper (`3.9.10`) | 核心後端執行環境、條件式裝配、WebMVC、Actuator |
| **L1 偵測與檔案引擎** | **Google RE2/J `1.9`**、**Aho-Corasick `0.6.3`**、**Guava `33.8.0`**、**Apache Tika `4.2.0`** | 無 ReDoS 正則掃描、多關鍵字詞典自動機、EDM `BloomFilter`、多格式文件解析與 ZIP Bomb 防護 |
| **L2 地端 AI 擴充** | **ONNX Runtime `1.32.0`**、**DJL HuggingFace Tokenizers `0.40.0`**、**Spring AI `2.0.0`**、**Ollama** | JVM 內嵌 CPU NER 模型推論與本地小型語言模型語意複檢整合 |
| **持久化與 API 契約** | **Spring Data JPA**、**H2**（開發／測試內嵌庫）、**SpringDoc OpenAPI 3 (`3.2.1`)**、Jakarta Validation | 策略／規則／詞典／去敏稽核持久化與 Swagger UI 互動式文件 |
| **容器化與部署編排** | **Docker**（Multi-stage Eclipse Temurin 21 glibc 映像）、**Docker Compose** | 獨立或整合式拉起 Ollama、模型初始化、ONNX 匯出器與本模組 |

---

## 快速開始

```bash
# 1. 執行完整自動化測試（79 項單元與整合測試，無須外部資料庫或 AI 模型）
.\mvnw.cmd clean test                                    # Windows (PowerShell)
./mvnw clean test                                        # macOS / Linux

# 2. 以預設純 L1 輕量模式啟動（讀取 application.yml，所有 L2 AI 預設關閉）
.\mvnw.cmd spring-boot:run

# 3. 啟用 L2 本地 Ollama 語意複檢（疊加 application-ai.yml，需先啟動本機 Ollama）
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=ai"
```

啟動後可於本機瀏覽以下入口（預設埠 `8080`）：

* **Swagger UI（完整 REST API 規格與線上試打）**：`http://localhost:8080/swagger-ui.html`
* **H2 Console（本機資料表檢視）**：`http://localhost:8080/h2-console`
* **健康檢查**：`http://localhost:8080/actuator/health`

> 配置檔分工（`application.yml` vs `application-ai.yml`）、IntelliJ／Eclipse 啟動方式、各端點請求範例與一鍵驗收腳本請見 [doc/04-testing/](./doc/README.md#04-開發與驗收測試指南04-testing) 與 [docker-compose/README.md](./docker-compose/README.md)。

---

## 高層專案結構

```text
dlp-module/
├── Dockerfile                           # 多階段 Java 21 glibc 映像（支援 ONNX/DJL 原生函式庫）
├── docker-compose/                      # L2 Ollama、模型匯出器與容器化部署編排
├── doc/                                 # 專案總覽、架構設計、機制維護手冊、測試指南與範本檔
├── src/main/java/com/dlp/
│   ├── application/                     # UseCase (port/in)、Outbound Port (port/out)、Service、Assembler、shared/{command, query, dto, view, vo, exception}
│   ├── infrastructure/
│   │   ├── adapter/                     # Outbound Port 適配器匯聚層（協調引擎、外部服務與持久化）
│   │   ├── engine/                      # 本機技術引擎（detection/{model, pattern, dictionary, edm, ner}、extraction、masking）
│   │   ├── external/                    # 外部地端服務整合（semantic/ Ollama 語意複檢客戶端與防注入支援）
│   │   └── persistence/                 # 持久化 Entity、Repository 與 JSON 轉換器
│   ├── presentation/                    # REST Controller、Request/Response Resource、Assembler 與例外處理
│   └── config/                          # Spring Bean 條件裝配（config/）、外部化屬性（properties/）與初始資料（init/）
├── src/main/resources/                  # application.yml（完整主設定）與 application-ai.yml（ai Profile 快捷覆寫）
└── src/test/java/com/dlp/               # 完整 UseCase、引擎、L2 AI 條件裝配、Mock Ollama 與 REST API 測試
```

---

## 文件導覽

所有細部架構設計、演算法公式、API 操作範例與驗收劇本皆收錄於 **[doc/README.md](./doc/README.md)**（內含依角色分類之建議閱讀路徑）：

* **專案總覽與規劃**：[系統架構與技術棧](./doc/01-overview/dlp-architecture-and-tech-stack.md) ｜ [實作路線圖（P0–P4）](./doc/01-overview/implementation-roadmap.md) ｜ [產品與技術 Backlog](./doc/01-overview/backlog.md)
* **系統與資料設計**：[Outbound Ports 契約](./doc/02-architecture/outbound-ports.md) ｜ [持久化資料表設計](./doc/02-architecture/persistence-entity-design.md) ｜ [EDM 設計](./doc/02-architecture/exact-data-match-design.md) ｜ [外部 KMS 委派設計](./doc/02-architecture/external-kms-delegation-design.md) ｜ [自訂正則規則庫設計](./doc/02-architecture/custom-pattern-rule-design.md) ｜ [策略覆寫與詞典設計](./doc/02-architecture/policy-override-and-dictionary-db-design.md) ｜ [L2 本地 AI 設計](./doc/02-architecture/l2-local-ai-detection-design.md)
* **偵測與計分維護手冊**：[純文字掃描總覽](./doc/03-mechanism/text-inspection-mechanism-maintenance.md) ｜ [敏感詞典](./doc/03-mechanism/dictionary-detection-mechanism.md) ｜ [EDM 維護手冊](./doc/03-mechanism/edm-detection-mechanism.md) ｜ [四階段計分明細（Stage 1–4）](./doc/03-mechanism/scoring/stage-1-format-screening.md)
* **開發與驗收測試指南**：[API 測試指南](./doc/04-testing/api-testing-guide.md) ｜ [檔案 DLP 測試](./doc/04-testing/document-testing-guide.md) ｜ [L2 ONNX NER 測試](./doc/04-testing/l2-ner-testing-guide.md) ｜ [L2 Ollama 語意複檢測試](./doc/04-testing/l2-semantic-testing-guide.md) ｜ [完整測試索引](./doc/README.md#04-開發與驗收測試指南04-testing)
