# 可自訂正則規則庫與開放式驗證器升級設計（`PatternRuleEntity` & `PatternValidatorStrategy`）

> **對應排程**：**P3-11** ✅ 已完成（詳見 [implementation-roadmap.md](../01-overview/implementation-roadmap.md) 與 [backlog.md](../01-overview/backlog.md)）。  
> **參考標竿**：Google Cloud DLP（Built-in / Custom InfoTypes）、Microsoft Purview（Sensitive Information Types）、AWS Macie（Managed / Custom Data Identifiers）。

---

## 1. 背景與設計目標

早期 L1 結構化規則的 12 組正則、三段權重與上下文關鍵字寫死於 `Re2jPatternDetectionEngine`。當企業需要支援**多國法規個資**（美、日、歐、星等）或**新增雲端平台憑證**（Azure、Slack、Stripe、Anthropic 等）時，硬編碼模式需改碼重新部署。

本次升級遵循 **Function Configurable（參數驅動配置）** 與 **OCP（開閉原則）**，達成以下五大目標：
1. **規則資料驅動化**：將正則規則定義持久化至獨立資料表 `dlp_pattern_rule`（`PatternRuleEntity`），供維運人員透過 API 新增、停用與調校規則。
2. **開箱即用不流失**：啟動時由 `DlpDefaultPatternRuleInitializer` 以冪等方式預載 12 條台灣個資與通用開發憑證預設規則（標記 `builtIn = true`，來源集中於 `BuiltInPatternRuleCatalog`）。
3. **Function Configurable 參數化通用驗證器 + 開放式外掛策略（移除封閉 `enum`）**：
   * 以開放式 `validatorType` 字串代碼搭配彈性 JSON 欄位 **`validator_config`**，內建 **`WEIGHTED_MODULO`**、**`MOD97_IBAN`**、**`CIDR_MATCH`**、**`SHANNON_ENTROPY`**、**`LUHN`**、**`NONE`** 等通用數學驗證器，95% 跨國檢核碼（如日本 My Number、歐盟 IBAN）與多雲憑證**純 JSON 配置零寫碼上線**，同時保持微秒級效能與零 RCE 風險。
   * 透過策略介面 **`PatternValidatorStrategy`** + Spring DI 自動收攏機制，宿主專案可新增任意 `@Component` 策略 Bean 零改動核心模組擴充，並由 `GET /api/v1/dlp/pattern-rules/validators` 動態曝光。
4. **執行期零 DB 查詢與零 ReDoS**：寫入期強制通過 Google RE2/J 編譯預檢與對應策略之 `validateConfig()` 檢核；執行期由 `AtomicReference` 記憶體快照無鎖讀取。
5. **零破壞向後相容**：保留 `SensitivityType` 大類（支援一對多掛載多條規則），確保既有 API、策略與自動化測試零中斷。

---

## 2. 與既有 `PolicyRuleEntity` 的職責切分

為避免規則定義與策略微調混為一談，系統明確切分兩張資料表（無 JPA `@OneToMany` 綁定）：

| 資料表 / Entity | 角色定位 | 負責回答的問題 | 範例 |
| :--- | :--- | :--- | :--- |
| **`dlp_pattern_rule`**<br>(`PatternRuleEntity`，P3-11 新增) | **全域規則定義庫** | 「**怎麼偵測**某種機敏資料？」（正則、開放式驗證器代碼與 JSON 參數、區域標籤、預設三段分數與關鍵字） | `JP_MY_NUMBER`（`JP`、`WEIGHTED_MODULO`、`{"weights":[6,5,4,3,2,7,6,5,4,3,2],"modulo":11,...}`） |
| **`dlp_policy_rule`**<br>(`PolicyRuleEntity`，P3-12 接入) | **策略級覆寫表** | 「**在這套特定策略下**，要不要微調某分類的分數或上下文詞？」 | 客服策略下將 `TW_UNIFIED_BUSINESS_NO` 上下文加權調低以減少誤阻斷 |

---

## 3. `PatternRuleEntity` 資料表與充血模型設計

* **套件位置**：`com.dlp.infrastructure.persistence.patternrule.{entity, repository}`（嚴格遵守 `N + Entity` 命名規範與充血模型設計，無公開 Setter）。
* **資料表名稱**：`dlp_pattern_rule`

| 欄位名稱 | Java 型別 | 限制 | 說明 |
| :--- | :--- | :---: | :--- |
| `rule_id` | `String` | PK, `64` | 規則唯一主鍵（預設規則採固定可讀 ID，如 `pattern-tw-national-id`） |
| `rule_code` | `String` | UNIQUE, `64` | 唯一業務規則代碼（如 `TW_NATIONAL_ID`、`CLOUD_STRIPE_LIVE_KEY`、`JP_MY_NUMBER`） |
| `region` | `String` | NOT NULL, `16` | 適用區域標籤（`TW`、`US`、`JP`、`EU`、`GLOBAL`） |
| `category` | `String` | NOT NULL, `32` | 規則群組分類（`PII`、`FINANCE`、`CLOUD_SECRET`、`INFRA`） |
| `sensitivity_type` | `String` | NOT NULL, `64` | 歸屬機敏大類（對應 `SensitivityType`；支援一對多掛載多條規則） |
| `regex_pattern` | `String` | NOT NULL, `1000` | Google RE2/J 語法正則表達式（寫入前強制驗證可編譯） |
| `validator_type` | `String` | NOT NULL, `64` | 第二段開放式驗證器代碼（對應 `PatternValidatorRegistry` 中任意內建或外掛策略） |
| `validator_config` | `Map<String, Object>` | NOT NULL (JSON, `2000`) | 驗證器動態參數設定（經 `StringObjectMapJsonConverter` 儲存，如 `{"minEntropy": 3.3}` 或加權模數／IBAN／CIDR 參數） |
| `base_score` | `double` | NOT NULL | 第一段格式初篩基礎分（`0.0 ~ 1.0`） |
| `validation_boost_score` | `double` | NOT NULL | 第二段演算法校驗通過加分（`0.0 ~ 1.0`） |
| `context_boost_score` | `double` | NOT NULL | 第三段上下文視窗加分（`0.0 ~ 1.0`） |
| `context_keywords` | `List<String>` | NOT NULL (JSON) | 預設上下文關聯關鍵字清單（複用 `StringListJsonConverter`） |
| `built_in` | `boolean` | NOT NULL | 是否為系統內建預載規則（內建規則可停用或調參，但不允許硬刪除） |
| `enabled` | `boolean` | NOT NULL | 全域啟停開關 |
| `created_at` / `updated_at` | `Instant` | NOT NULL | 建立與最後更新時間（UTC） |

### 3.1 `region` 與 `category` 雙維度分類原則

為避免把「地理法規適用性」與「資安業務領域」混為一談，`dlp_pattern_rule` 將兩者明確拆為正交的雙維度標籤：

| 維度欄位 | 回答的問題 | 常見值與語意 |
| :--- | :--- | :--- |
| **`region`** | **這條規則受不受國家／地區法規限制？** | • **`GLOBAL`（全球通用）**：不限國家、全球格式一致之規則——不僅涵蓋雲端憑證，也包含 `CREDIT_CARD`、`EMAIL`、`INTERNAL_IP`、`CONNECTION_STRING`。<br>• **在地化代碼（`TW`、`JP`、`US`、`EU`、`SG`...）**：僅於特定國家／地區成立之法規格式或檢核碼（如台灣身分證／居留證／統編／手機市話、日本 My Number、歐盟 IBAN）。 |
| **`category`** | **這條規則屬於哪一種資安業務領域？** | • **`CLOUD_SECRET`**：雲端與開發憑證（AWS／GCP／OpenAI／Stripe／Slack 金鑰、JWT、PEM 私鑰）<br>• **`PII`**：個人識別資料（身分證、居留證、手機、Email）<br>• **`FINANCE`**：金融財務資料（信用卡、公司統編、IBAN）<br>• **`INFRA`**：網路與系統基礎設施（私有 IP、VPC CIDR、資料庫連線字串） |

> **分類對照範例**：`GLOBAL_EMAIL`（`region=GLOBAL`, `category=PII`）、`GLOBAL_CREDIT_CARD`（`region=GLOBAL`, `category=FINANCE`）、`CLOUD_DEFAULT_API_KEY`（`region=GLOBAL`, `category=CLOUD_SECRET`）、`TW_NATIONAL_ID`（`region=TW`, `category=PII`）。

---

## 4. 開放式 `PatternValidatorStrategy` 與參數化通用驗證器

徹底移除封閉 `enum + switch`，所有驗證器均實作純 Java 策略介面 `PatternValidatorStrategy`（`code()`、`description()`、`configSchema()`、`validateConfig(config)`、`create(config)`），由 `DlpEngineConfig` 自動合併內建 10 組策略與宿主專案透過 Spring DI 註冊的任意外掛策略：

### 4.1 系統內建 10 組驗證器清單（可透過 `GET /api/v1/dlp/pattern-rules/validators` 即時查詢）

| 開放代碼 (`validator_type`) | 類型 | `validator_config` 參數範例 | 跨國／多雲免寫碼適用場景 |
| :--- | :---: | :--- | :--- |
| **`NONE`** | 通用 | `{}` | 純格式規則（手機、市話、Email、私鑰標頭、連線字串、企業單號） |
| **`SHANNON_ENTROPY`** | 參數化通用 | `{"minEntropy": 3.3}` | **所有雲端憑證萬用驗證器**（AWS / GCP / Azure / GitHub / Stripe / Slack / JWT） |
| **`WEIGHTED_MODULO`** | 參數化通用 | `{"weights":[6,5,4,3,2,7,6,5,4,3,2], "modulo":11, "checkDigitMode":"COMPLEMENT_OR_ZERO_IF_GE_10"}` | **跨國加權檢核碼萬用引擎**（日本 12 碼 My Number、ISBN、企業加權編號，純 JSON 配置） |
| **`MOD97_IBAN`** | 參數化通用 | `{"allowedCountries":["DE","FR"], "minLength":15, "maxLength":34}` | 歐盟與全球 80+ 國銀行帳號 ISO 7064 Mod 97-10 檢核 |
| **`CIDR_MATCH`** | 參數化通用 | `{"cidrs":["10.0.0.0/8", "100.64.0.0/10"]}` | 自訂企業內網、雲端 VPC 與 CGNAT 專線 IPv4 網段比對 |
| **`LUHN`** | 參數化通用 | `{"minDigits":13, "maxDigits":19, "rejectAllSame":true}` | 全球信用卡號、IMEI 與金融卡號 Luhn 檢核 |
| **`TW_NATIONAL_ID`** | 台灣在地 | `{}` | 台灣國民身分證字號官方縣市碼與加權檢核 |
| **`TW_RESIDENT_CERTIFICATE`** | 台灣在地 | `{}` | 台灣新／舊式外僑居留證加權檢核 |
| **`TW_UBN_2023`** | 台灣在地 | `{}` | 台灣財政部 2023 新制 8 碼統一編號乘數檢核 |
| **`PRIVATE_IPV4`** | 內建標準 | `{}` | RFC 1918 私有網段與 `127/8` 迴路網段 |

### 4.2 宿主專案外掛擴充方式（零修改 `dlp-module` 核心）
若特定企業需要高度客製的專有演算法，宿主專案只需宣告一個實作 `PatternValidatorStrategy` 的 `@Component` Bean：
```java
@Component
public class CustomBankChecksumStrategy implements PatternValidatorStrategy {
    @Override public String code() { return "CUSTOM_BANK_CHECKSUM"; }
    @Override public String description() { return "本行專有帳戶檢核演算法"; }
    @Override public Predicate<String> create(Map<String, Object> config) { ... }
}
```
Spring 啟動時會自動注入至 `PatternValidatorRegistry`，立即於管理 API 與 `/validators` 探索端點生效，完全符合 OCP。

---

## 5. 執行期架構與熱重載機制

```mermaid
flowchart LR
    subgraph Admin["維運管理路徑（雙重寫入預檢）"]
        API["POST / PUT /api/v1/dlp/pattern-rules"] --> UC["Create / Update PatternRuleUseCase"]
        UC --> VAL["1. RE2/J Pattern.compile 語法預檢\n2. PatternValidatorRegistry.validate(type, config)"]
        VAL --> DB[("dlp_pattern_rule")]
        DB --> RELOAD["觸發 PatternRuleReloaderPort.reload()"]
    end

    subgraph Runtime["高併發掃描路徑（零 DB 查詢）"]
        SNAP["AtomicReference&lt;Map&lt;SensitivityType, List&lt;PatternRuleSpec&gt;&gt;&gt;"]
        SCAN["Re2jPatternDetectionEngine.scan()"] --> SNAP
    end

    RELOAD -. "無鎖 Copy-on-Write 原子切換快照" .-> SNAP
```

### 關鍵設計重點
1. **一對多規則清單**：引擎快照為 **`Map<SensitivityType, List<PatternRuleSpec>>`**，使同一機敏大類（如 `API_KEY`）可同時掛載多條獨立的雲端規則，各自維護正則、動態驗證器參數與啟停狀態。
2. **啟動冪等預載**：透過 `DlpDefaultPatternRuleInitializer` 於啟動時補齊 12 條預設規則（`builtIn = true`），若維運人員曾手動修改過內建規則則不覆寫，並同步熱載入全部啟用規則。
3. **無鎖原子切換（Copy-on-Write）**：重載時先於背景完整編譯新快照與各策略 `Predicate`，全部成功才呼叫 `snapshotRef.set(newSnapshot)`；任何配置錯誤於寫入前即被阻斷，絕不污染線上快照。

---

## 6. 已實作之六角形架構元件

* **Application Layer**：
  * Inbound Ports：`CreatePatternRuleUseCase`、`UpdatePatternRuleUseCase`、`GetPatternRuleUseCase`、`ListPatternRuleUseCase`、`ListPatternValidatorUseCase`
  * Outbound Ports：`PatternRuleRepositoryPort`、`PatternRuleReloaderPort`
  * Services：`PatternRuleCommandService`、`PatternRuleQueryService`
* **Infrastructure Layer**：
  * Persistence：`infrastructure/persistence/patternrule/{entity/PatternRuleEntity, repository/PatternRuleJpaRepository}` + `converter/StringObjectMapJsonConverter`
  * Engine：`infrastructure/engine/detection/pattern/`（`Re2jPatternDetectionEngine`）、`pattern/catalog/`（`BuiltInPatternRuleCatalog`）、`pattern/validator/`（`PatternValidatorStrategy`、`PatternValidatorRegistry`、`BuiltInPatternValidatorStrategies`）、`pattern/validator/strategy/`（6 組參數化通用引擎）與 `pattern/validator/support/`（`PatternChecksumValidators`、`ValidatorConfigHelper`）
  * Adapters：`PatternRuleRepositoryAdapter`、`PatternRuleReloaderAdapter`
* **Presentation Layer**：
  * `DlpPatternRuleController`（`POST / PUT / GET /api/v1/dlp/pattern-rules` 與 `GET /api/v1/dlp/pattern-rules/validators`）、純資料載體 Resource 與 `PatternRuleResourceAssembler`。
