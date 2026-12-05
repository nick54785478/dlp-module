# 可自訂正則規則庫升級設計（`PatternRuleEntity` & `ValidatorRegistry`）

> **對應排程**：排定於 **P3-11**（緊接於 P2 EDM / KMS 完成之後，詳見 [implementation-roadmap.md](../01-overview/implementation-roadmap.md) 與 [backlog.md](../01-overview/backlog.md)）。  
> **參考標竿**：Google Cloud DLP（Built-in / Custom InfoTypes）、Microsoft Purview（Sensitive Information Types）、AWS Macie（Managed / Custom Data Identifiers）。

---

## 1. 背景與設計目標

目前 L1 結構化規則的 12 組正則、三段權重與上下文關鍵字寫死於 `Re2jPatternDetectionEngine.buildDefaultRules()`。當未來需要支援**多國法規個資**（美、日、歐、星等）或**新增雲端平台憑證**（Azure、Slack、Stripe、Anthropic 等）時，硬編碼模式需修改程式碼並重新部署。

本次升級目標為：
1. **規則資料驅動化**：將正則規則定義持久化至獨立資料表 `dlp_pattern_rule`（`PatternRuleEntity`），供維運人員透過 API 新增、停用與調校規則。
2. **開箱即用不流失**：啟動時由初始化器以冪等方式預載現行 12 條台灣與通用開發憑證預設規則（標記 `builtIn = true`）。
3. **演算法驗證可插拔**：以 `ValidatorRegistry` 代碼對應確定性校驗器（特別是 `SHANNON_ENTROPY` + `minEntropy`，讓所有新雲端 API Key 零寫碼上線）。
4. **執行期零 DB 查詢與零 ReDoS**：寫入期強制用 Google RE2/J 編譯預檢語法，執行期改由 `AtomicReference` 記憶體快照無鎖讀取，確保維持毫秒級掃描效能。
5. **零破壞向後相容**：採「路徑 A（`ruleCode` 自由擴充 + 保留 `SensitivityType` 大類）」，確保既有 API、策略與自動化測試零中斷。

---

## 2. 與既有 `PolicyRuleEntity` 的職責切分

為避免規則定義與策略微調混為一談，系統明確切分兩張資料表（無 JPA `@OneToMany` 綁定）：

| 資料表 / Entity | 角色定位 | 負責回答的問題 | 範例 |
| :--- | :--- | :--- | :--- |
| **`dlp_pattern_rule`**<br>(`PatternRuleEntity`，本次新增) | **全域規則定義庫** | 「**怎麼偵測**某種機敏資料？」（正則、驗證器、熵門檻、區域標籤、預設三段分數與關鍵字） | `CLOUD_STRIPE_LIVE_KEY`（`GLOBAL`、`API_KEY`、`sk_live_...`、`SHANNON_ENTROPY >= 3.3`） |
| **`dlp_policy_rule`**<br>(`PolicyRuleEntity`，既有) | **策略級覆寫表** | 「**在這套特定策略下**，要不要微調某分類的分數或上下文詞？」 | 客服策略下將 `TW_UNIFIED_BUSINESS_NO` 上下文加權調低以減少誤阻斷 |

---

## 3. `PatternRuleEntity` 資料表與充血模型設計

* **套件位置**：`com.dlp.infrastructure.persistence.patternrule.{entity, repository}`（嚴格遵守 `N + Entity` 命名規範與充血模型設計，不提供公開 Setter）。
* **資料表名稱**：`dlp_pattern_rule`

| 欄位名稱 | Java 型別 | 限制 | 說明 |
| :--- | :--- | :---: | :--- |
| `rule_id` | `String` | PK, `64` | 規則唯一主鍵（預設規則採固定可讀 ID，如 `pattern-tw-national-id`） |
| `rule_code` | `String` | UNIQUE, `64` | 唯一業務規則代碼（如 `TW_NATIONAL_ID`、`CLOUD_STRIPE_KEY`、`US_SSN`） |
| `region` | `String` | NOT NULL, `16` | 適用區域標籤（`TW`、`US`、`JP`、`EU`、`GLOBAL`） |
| `category` | `String` | NOT NULL, `32` | 規則群組分類（`PII`、`FINANCE`、`CLOUD_SECRET`、`INFRA`） |
| `sensitivity_type` | `String` | NOT NULL, `64` | 歸屬機敏大類（對應 `SensitivityType`；支援一對多，例如 `API_KEY` 下可同時掛載 AWS / GCP / Stripe / Slack 多條規則） |
| `regex_pattern` | `String` | NOT NULL, `1000` | Google RE2/J 語法正則表達式（寫入前強制驗證可編譯） |
| `validator_type` | `String` | NOT NULL, `64` | 第二段確定性驗證器代碼（對應 `ValidatorRegistry`） |
| `min_entropy` | `Double` | NULLABLE | 當 `validator_type = SHANNON_ENTROPY` 時使用之最低資訊熵門檻（bits/char） |
| `base_score` | `double` | NOT NULL | 第一段格式初篩基礎分（`0.0 ~ 1.0`） |
| `validation_boost_score` | `double` | NOT NULL | 第二段演算法校驗通過加分（`0.0 ~ 1.0`） |
| `context_boost_score` | `double` | NOT NULL | 第三段上下文視窗加分（`0.0 ~ 1.0`） |
| `context_keywords` | `List<String>` | NOT NULL (JSON) | 預設上下文關聯關鍵字清單（複用 `StringListJsonConverter`） |
| `built_in` | `boolean` | NOT NULL | 是否為系統內建預載規則（內建規則可停用或調參，但不允許硬刪除） |
| `enabled` | `boolean` | NOT NULL | 全域啟停開關 |
| `created_at` / `updated_at` | `Instant` | NOT NULL | 建立與最後更新時間（UTC） |

---

## 4. `ValidatorRegistry` 可插拔驗證器設計

第二段確定性演算法留在 Java 程式碼內，透過不可變代碼註冊表對接資料庫規則：

| `validator_type` 代碼 | 對應實作 | 跨國／雲端適用性 |
| :--- | :--- | :--- |
| `NONE` | `value -> true`（格式通過即進入第三段） | 適用所有純格式規則（手機、市話、Email、私鑰標頭、連線字串） |
| `TW_NATIONAL_ID` | `PatternChecksumValidators::isValidTaiwanNationalId` | 台灣國民身分證字號 |
| `TW_RESIDENT_CERTIFICATE` | `PatternChecksumValidators::isValidTaiwanResidentCertificate` | 台灣新／舊式居留證 |
| `TW_UBN_2023` | `PatternChecksumValidators::isValidTaiwanUnifiedBusinessNo` | 台灣 2023 新制統一編號 |
| `LUHN` | `PatternChecksumValidators::isValidCreditCardLuhn` | 跨國通用（全球 Visa / Master / JCB / Amex 卡號） |
| `PRIVATE_IPV4` | `PatternChecksumValidators::isValidPrivateIpv4` | 跨國通用（RFC 1918 + `127/8`） |
| `SHANNON_ENTROPY` | `v -> shannonEntropy(v) >= minEntropy` | **雲端憑證萬用驗證器**（AWS / GCP / Azure / GitHub / Stripe / Slack / JWT 皆可零寫碼套用） |
| *(未來擴充)* `EU_IBAN_MOD97` / `JP_MY_NUMBER` / `US_SSN` | 後續依多國需求註冊對應檢核演算法 | 按需擴充，不影響既有規則 |

---

## 5. 執行期架構與熱重載機制

```mermaid
flowchart LR
    subgraph Admin["維運管理路徑（寫入期預檢）"]
        API["POST / PUT /api/v1/dlp/pattern-rules"] --> UC["Create / Update PatternRuleUseCase"]
        UC --> VAL["1. RE2/J Pattern.compile 預檢語法\n2. 驗證 validatorType 存在"]
        VAL --> DB[("dlp_pattern_rule")]
        DB --> RELOAD["觸發引擎 reloadSnapshot()"]
    end

    subgraph Runtime["高併發掃描路徑（零 DB 查詢）"]
        SNAP["AtomicReference&lt;Map&lt;SensitivityType, List&lt;PatternRuleSpec&gt;&gt;&gt;"]
        SCAN["Re2jPatternDetectionEngine.scan()"] --> SNAP
    end

    RELOAD -. "原子切換預編譯不可變快照" .-> SNAP
```

### 關鍵設計重點
1. **一對多規則清單**：引擎快照由原本的 `Map<SensitivityType, PatternRuleSpec>` 升級為 **`Map<SensitivityType, List<PatternRuleSpec>>`**，使同一機敏大類（例如 `API_KEY`）底下可以掛載多條獨立的雲端規則（AWS、GCP、GitHub、OpenAI、Stripe、Slack），個別維護正則、熵門檻與啟停狀態。
2. **啟動冪等預載**：透過 `DlpDefaultPatternRuleInitializer` 於啟動時補齊 12 條預設規則（`builtIn = true`），若維運人員曾手動修改過內建規則則不覆寫。
3. **無鎖原子切換（Copy-on-Write）**：重載時先於背景完整編譯新快照，全部編譯成功才呼叫 `snapshotRef.set(newSnapshot)`；若單條規則異常絕不污染線上快照。

---

## 6. 兩階段演進路徑（`SensitivityType` 開放性）

* **階段一（路徑 A，優先實作）**：保留 `SensitivityType` enum 作為大類，允許在既有大類（如 `API_KEY`、`BANK_ACCOUNT`、`CONNECTION_STRING`）下自由新增任意 `ruleCode` 與 `region`。**優點**：零破壞、最快落地。
* **階段二（路徑 B，見 `BL-05`）**：若跨國業務要求將 `US_SSN`、`JP_MY_NUMBER`、`EU_IBAN` 直接作為策略 `enabledTypes` 的一級獨立分類，再將 `SensitivityType` 由 `enum` 演進為開放式值物件（`record SensitivityType(String code)` 附內建常數），即可無縫升級。

---

## 7. 預計新增之六角形架構元件

* **Application Layer**：
  * Inbound Ports：`CreatePatternRuleUseCase`、`UpdatePatternRuleUseCase`、`ListPatternRuleUseCase`
  * Outbound Port：`PatternRuleRepositoryPort`（遵循 `N + Repository + Port`）
  * Services：`PatternRuleCommandService`、`PatternRuleQueryService`
* **Infrastructure Layer**：
  * Persistence：`infrastructure/persistence/patternrule/{entity/PatternRuleEntity, repository/PatternRuleJpaRepository}`
  * Engine：`infrastructure/engine/detection/pattern/PatternValidatorRegistry` + `Re2jPatternDetectionEngine` 支援 `reload(List<PatternRuleSpec>)`
  * Adapter：`PatternRuleRepositoryAdapter`
* **Presentation Layer**：
  * `DlpPatternRuleController`（`POST / PUT / GET /api/v1/dlp/pattern-rules`）與對應纯資料載體 Resource + `PatternRuleResourceAssembler`。
