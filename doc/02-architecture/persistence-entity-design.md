# 持久化實體（Persistence Entity）設計規格書

> 本文件說明基礎設施層 `infrastructure/persistence/policy`、`infrastructure/persistence/rule`、`infrastructure/persistence/patternrule`、`infrastructure/persistence/dictionary`、`infrastructure/persistence/audit` 與 `infrastructure/persistence/finding` 六組持久化 Entity 的**定位、核心用途、資料模型關聯（ERD）、欄位規格**與**資安隱私約束**。

---

## 1. 六個 Entity 的定位與核心用途

在六角形架構下，這六個 Entity 屬於 **Infrastructure Layer 內部持久化模型**，僅供 `repository/` 與 `adapter/` 使用，嚴禁直接暴露至 `application.port.out` 或表現層。

| 模組目錄 | JPA Entity 類別 | Spring Data Repository | 對應資料表 | 對接 Outbound Port | 核心用途 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `persistence/policy` | `PolicyEntity` | `PolicyJpaRepository` | `dlp_policy` | `PolicyRepositoryPort` | **防護策略主表持久化**：儲存不同業務管道的防護策略、啟用的機敏分類、三段風險閾值與遮罩模式。 |
| `persistence/rule` | `PolicyRuleEntity` | `PolicyRuleJpaRepository` | `dlp_policy_rule` | `PolicyRuleRepositoryPort` | **策略級規則覆寫持久化（P3-12 正式接入管線）**：針對特定策略覆寫各機敏類型的三段評分、上下文關鍵字與單項啟停（內建策略級記憶體快取與寫入失效）。 |
| `persistence/patternrule` | `PatternRuleEntity` *(P3-11)* | `PatternRuleJpaRepository` | `dlp_pattern_rule` | `PatternRuleRepositoryPort` | **全域 L1 正則規則定義庫持久化**：儲存內建 12 條預設規則與維運人員自訂之跨國／多雲規則（RE2/J 正則、開放式 `validator_type` 與彈性 `validator_config` JSON），寫入後熱重載至無鎖記憶體快照。 |
| `persistence/dictionary` | **`DictionaryKeywordEntity`** *(P3-12 新增)* | **`DictionaryKeywordJpaRepository`** | **`dlp_dictionary_keyword`** | **`DictionaryKeywordRepositoryPort`** | **L1 敏感詞典持久化與熱重載**：儲存啟動預載之 10 個內建機密標記與維運人員動態維護之專案代號／黑名單（不分大小寫唯一），異動後背景重建 Aho-Corasick `Trie` 無鎖原子熱切換。 |
| `persistence/audit` | `InspectionAuditEntity` | `InspectionAuditJpaRepository` | `dlp_inspection_audit` | `AuditRecorderPort` / `AuditRepositoryPort` | **掃描稽核主表持久化與查詢（P3-13 開放檢索與統計）**：保存每一次非放行掃描的處置摘要、追蹤識別碼與風險分數，並支援多條件分頁檢索與統計聚合。 |
| `persistence/finding` | `InspectionFindingEntity` | `InspectionFindingJpaRepository` | `dlp_inspection_finding` | `AuditRecorderPort` / `AuditRepositoryPort` | **機敏命中明細持久化與查詢**：獨立保存每筆命中的偵測器來源、區間與已遮罩證據片段（僅以 `inspectionId` 邏輯關聯，不綁定 JPA 關聯），供單筆詳情回查與偵測器統計分析。 |

### 1.1 白話理解：為什麼要分成這 6 張表？

可以把 DLP 想像成一個**「機場安檢站」**，這 6 張表分為兩大陣營——**4 張「檢查前要看的規則、詞典與策略手冊」** 與 **2 張「檢查後要留的通報紀錄」**：

**檢查前讀取（策略、規則庫與敏感詞典）**

1. **`PolicyEntity`（`dlp_policy`）＝ 安檢站總則手冊**：不同入口嚴格度不同（例如外部 AI 對話要嚴格阻斷、內網系統只需打碼或觀察），用來保存每套策略的總開關、要查哪些機敏分類、三段門檻（`audit / mask / block`）與打碼方式。
2. **`PolicyRuleEntity`（`dlp_policy_rule`）＝ 特定入口的微調細則**：針對某一特定策略覆寫分數、上下文關鍵字或單項停用（例如 AI 嚴格通道提高統編分數、客服通道單項停用 Email），**不影響其他策略**。
3. **`PatternRuleEntity`（`dlp_pattern_rule`）＝ 結構化違禁品辨識圖鑑（全域 L1 正則規則庫）**：回答「**怎麼辨識**某種格式化的機敏資料？」——收錄所有內建 12 條台灣／通用規則與維運人員動態新增的跨國／多雲規則。掃描期從啟動／異動時熱重載的記憶體快照毫秒讀取。
4. **`DictionaryKeywordEntity`（`dlp_dictionary_keyword`）＝ 機密禁語與專案代號詞典（L1 敏感詞典）**：回答「哪些沒有固定格式、但代表高度機密的詞彙需要攔截？」——收錄啟動預載之 10 個內建機密標記與動態新增的併購代號／黑名單，異動後無鎖熱重載至 Aho-Corasick `Trie` 自動機。

**檢查後寫入（稽核庫，只新增不修改）**

5. **`InspectionAuditEntity`（`dlp_inspection_audit`）＝ 安檢通報主單（一次掃描 ＝ 1 筆）**：類比「訂單主檔」，僅記錄非放行（非 `ALLOW`）事件之總覽（追蹤碼 `traceId`、套用策略、來源管道、最高分、命中總數、最終處置動作），方便快速查詢事件列表與資安統計報表。
6. **`InspectionFindingEntity`（`dlp_inspection_finding`）＝ 違禁品明細（抓到 1 處機敏 ＝ 1 筆）**：一次掃描可能同時抓到多處機敏資料（例如同時含身分證、信用卡與 API Key）。明細表逐筆記錄每個命中的分類、文字起訖位置、個別分數、觸發偵測器與**已去敏的證據片段**，供排查誤報與規則歸因，同時絕不存原始明文以防二次外洩。

### 1.2 實例串聯：一次掃描會如何讀寫這 6 張表？

假設待檢文字為 `"客戶 A123456789，卡號 4532-0151-1283-0366"`：

1. **啟動／熱重載期讀 `dlp_pattern_rule` 與 `dlp_dictionary_keyword`**：分別預編譯 RE2/J 正則快照與 Aho-Corasick `Trie` 快照（**執行期掃描零 DB 查詢、零鎖競爭**）。
2. **讀 `dlp_policy`（1 筆）**：取得套用策略的啟用分類（身分證、信用卡）與三段門檻（`0.4 / 0.7 / 0.9`）。
3. **讀 `dlp_policy_rule`（命中 `PolicyRuleRepositoryAdapter` 記憶體快取）**：套用該策略下特定分類之三段分數、上下文關鍵字或單項停用覆寫（無覆寫則沿用全域預設）。
4. **寫 `dlp_inspection_audit`（1 筆）**：記錄本次請求共抓到 `2` 筆機敏資料、最高分 `1.0`、最終處置 `BLOCK`。
5. **寫 `dlp_inspection_finding`（2 筆）**：
   * 明細 1：`TW_NATIONAL_ID`、位置 `[3, 13)`、分數 `0.8`、偵測器 `pattern-re2j`、去敏證據 `TW_NATIONAL_ID:A12****789`
   * 明細 2：`CREDIT_CARD`、位置 `[17, 36)`、分數 `1.0`、偵測器 `pattern-re2j`、去敏證據 `CREDIT_CARD:4532***********0366`

---

## 2. 實體關聯圖（ERD）

```mermaid
erDiagram
    dlp_policy ||--o{ dlp_policy_rule : "has policy overrides"
    dlp_policy ||--o{ dlp_inspection_audit : "applied to"
    dlp_inspection_audit ||--o{ dlp_inspection_finding : "contains findings"

    dlp_policy {
        string policy_id PK
        string name UK
        string description
        boolean enabled
        boolean default_policy
        json enabled_sensitivity_types
        double audit_threshold
        double mask_threshold
        double block_threshold
        string default_action
        string masking_mode
        timestamp created_at
        timestamp updated_at
    }

    dlp_policy_rule {
        string rule_id PK
        string policy_id FK
        string sensitivity_type
        boolean enabled
        double base_score
        double validation_boost_score
        json context_keywords
        double context_boost_score
        timestamp created_at
        timestamp updated_at
    }

    dlp_pattern_rule {
        string rule_id PK
        string rule_code UK
        string region
        string category
        string sensitivity_type
        string regex_pattern
        string validator_type
        json validator_config
        double base_score
        double validation_boost_score
        double context_boost_score
        json context_keywords
        boolean built_in
        boolean enabled
        timestamp created_at
        timestamp updated_at
    }

    dlp_dictionary_keyword {
        string keyword_id PK
        string keyword
        string normalized_keyword UK
        string category
        double confidence_score
        string description
        boolean built_in
        boolean enabled
        timestamp created_at
        timestamp updated_at
    }

    dlp_inspection_audit {
        string inspection_id PK
        string trace_id
        string policy_id FK
        string channel
        string detected_mime_type
        string disposition_action
        double highest_score
        int finding_count
        json detected_types
        timestamp inspected_at
    }

    dlp_inspection_finding {
        string finding_id PK
        string inspection_id FK
        string sensitivity_type
        int start_index
        int end_index
        double confidence_score
        string detector_name
        string masked_snippet
        timestamp created_at
    }
```

> 註：`dlp_pattern_rule`（全域 L1 正則規則）與 `dlp_dictionary_keyword`（全域 L1 敏感詞典）皆透過無鎖記憶體快照驅動掃描引擎，與策略 `enabled_sensitivity_types` 採邏輯對應，不建立外鍵強耦合。

---

## 3. 策略、規則庫與敏感詞典持久化模型設計

### 3.1 `PolicyEntity`（對應表：`dlp_policy`）
**用途**：定義一套完整的 DLP 防護策略主檔，控制要檢查哪些機敏類型、分數達多少觸發告警／遮罩／阻斷，以及採用哪種不可逆遮罩模式。

| 欄位名稱（Java / DB） | 型別 | 必填 | 說明 |
| :--- | :--- | :---: | :--- |
| `policyId` / `policy_id` | `String` (PK) | ✅ | 策略唯一識別碼 |
| `name` / `name` | `String` (UK) | ✅ | 策略名稱（如 `default-tw-dlp`、`ai-assistant-strict-dlp`） |
| `description` / `description` | `String` | - | 策略用途與適用管道說明 |
| `enabled` / `enabled` | `boolean` | ✅ | 是否啟用此策略 |
| `defaultPolicy` / `default_policy` | `boolean` | ✅ | 是否為系統預設策略（未指定 `policyId` 時套用） |
| `enabledSensitivityTypes` / `enabled_sensitivity_types` | `List<String>` (JSON) | ✅ | 啟用偵測的 `SensitivityType` 清單 |
| `auditThreshold` / `audit_threshold` | `double` | ✅ | 觸發 `AUDIT` 的最低分數門檻（0.0 ~ 1.0） |
| `maskThreshold` / `mask_threshold` | `double` | ✅ | 觸發 `MASK` / `DELEGATE_ENCRYPT` 的最低分數門檻 |
| `blockThreshold` / `block_threshold` | `double` | ✅ | 觸發 `BLOCK` 的最低分數門檻 |
| `defaultAction` / `default_action` | `String` | ✅ | 預設處置動作代碼（對應 `DispositionAction`） |
| `maskingMode` / `masking_mode` | `String` | ✅ | 無金鑰不可逆遮罩模式（對應 `MaskingMode`） |
| `createdAt` / `created_at` | `Instant` | ✅ | 建立時間（UTC） |
| `updatedAt` / `updated_at` | `Instant` | ✅ | 最後更新時間（UTC） |

**已定義索引**：

* `UK_dlp_policy_name (name)`：確保策略名稱唯一。
* `idx_dlp_policy_enabled_default (enabled, default_policy)`：加速查詢系統預設啟用策略。

### 3.2 `PolicyRuleEntity`（對應表：`dlp_policy_rule`）
**用途**：策略級細粒度覆寫三段式防誤報評分參數（基礎分、演算法驗證加分、上下文關鍵字與加分），讓不同業務線能針對高誤報規則微調，不需改程式碼。

| 欄位名稱（Java / DB） | 型別 | 必填 | 說明 |
| :--- | :--- | :---: | :--- |
| `ruleId` / `rule_id` | `String` (PK) | ✅ | 策略規則唯一識別碼 |
| `policyId` / `policy_id` | `String` (FK) | ✅ | 所屬策略識別碼（關聯 `dlp_policy.policy_id`） |
| `sensitivityType` / `sensitivity_type` | `String` | ✅ | 對應之機敏資料分類代碼 |
| `enabled` / `enabled` | `boolean` | ✅ | 單條策略覆寫規則啟停開關 |
| `baseScore` / `base_score` | `double` | ✅ | 格式初篩命中基礎分數 |
| `validationBoostScore` / `validation_boost_score` | `double` | ✅ | 檢核碼／Luhn／資訊熵通過加權分數 |
| `contextKeywords` / `context_keywords` | `List<String>` (JSON) | - | 上下文視窗關聯關鍵字（如「身分證」、「統編」） |
| `contextBoostScore` / `context_boost_score` | `double` | ✅ | 命中上下文關鍵字加權分數 |
| `createdAt` / `created_at` | `Instant` | ✅ | 建立時間（UTC） |
| `updatedAt` / `updated_at` | `Instant` | ✅ | 最後更新時間（UTC） |

**已定義索引**：

* `UK_dlp_policy_rule_policy_type (policy_id, sensitivity_type)`：確保同一策略下每種機敏分類僅有一筆覆寫規則。

### 3.3 `PatternRuleEntity`（對應表：`dlp_pattern_rule`，P3-11 新增）
**用途**：全域 L1 結構化正則偵測規則定義庫，採 **Function Configurable** 設計，支援啟動冪等預載 12 條內建預設規則（`builtIn = true`）、4 筆示範自訂範本（`builtIn = false, enabled = false`），以及維運人員透過 `/api/v1/dlp/pattern-rules` 免發版擴充跨國法規與多雲憑證並即時熱重載生效。詳見 [custom-pattern-rule-design.md](./custom-pattern-rule-design.md)。

| 欄位名稱（Java / DB） | 型別 | 必填 | 說明 |
| :--- | :--- | :---: | :--- |
| `ruleId` / `rule_id` | `String` (PK, `64`) | ✅ | 規則唯一主鍵（內建規則如 `pattern-tw-national-id`、自訂規則自動產生 UUID） |
| `ruleCode` / `rule_code` | `String` (UK, `64`) | ✅ | 唯一業務規則代碼（大寫正規化，如 `TW_NATIONAL_ID`、`CLOUD_STRIPE_LIVE_KEY`、`SAMPLE_JP_MY_NUMBER`） |
| `region` / `region` | `String` (`16`) | ✅ | 適用區域標籤（`TW`、`US`、`JP`、`EU`、`GLOBAL`） |
| `category` / `category` | `String` (`32`) | ✅ | 規則群組分類（`PII`、`FINANCE`、`CLOUD_SECRET`、`INFRA`） |
| `sensitivityType` / `sensitivity_type` | `String` (`64`) | ✅ | 歸屬機敏資料大類代碼（對應 `SensitivityType`，支援同大類一對多掛載） |
| `regexPattern` / `regex_pattern` | `String` (`1000`) | ✅ | Google RE2/J 語法正則表達式（寫入前強制經 `Pattern.compile` 預檢無 ReDoS） |
| `validatorType` / `validator_type` | `String` (`64`) | ✅ | 開放式第二段驗證器代碼（對應 `PatternValidatorRegistry`，如 `SHANNON_ENTROPY`、`WEIGHTED_MODULO`、`MOD97_IBAN`、`CIDR_MATCH`、`LUHN`、`NONE` 或外掛代碼） |
| `validatorConfig` / `validator_config` | `Map<String, Object>` (JSON, `2000`) | ✅ | 驗證器動態參數設定（經 `StringObjectMapJsonConverter` 儲存，如 `{"minEntropy":3.3}` 或加權模數／IBAN／CIDR 參數；無須參數時為 `{}`） |
| `baseScore` / `base_score` | `double` | ✅ | 第一段格式初篩基礎分數（0.0 ~ 1.0） |
| `validationBoostScore` / `validation_boost_score` | `double` | ✅ | 第二段演算法校驗通過加分（0.0 ~ 1.0） |
| `contextBoostScore` / `context_boost_score` | `double` | ✅ | 第三段上下文視窗關鍵字加分（0.0 ~ 1.0） |
| `contextKeywords` / `context_keywords` | `List<String>` (JSON, `2000`) | ✅ | 預設上下文關聯關鍵字清單（經 `StringListJsonConverter` 儲存） |
| `builtIn` / `built_in` | `boolean` | ✅ | 是否為系統啟動預載之內建規則（可停用或調參，更新時不可篡改此旗標） |
| `enabled` / `enabled` | `boolean` | ✅ | 全域啟停開關（異動後立即觸發記憶體規則快照無鎖熱重載） |
| `createdAt` / `created_at` | `Instant` | ✅ | 建立時間（UTC，`updatable = false`） |
| `updatedAt` / `updated_at` | `Instant` | ✅ | 最後更新時間（UTC） |

**已定義索引**：

* `UK_dlp_pattern_rule_code (rule_code)`：確保業務規則代碼全域唯一。
* `idx_dlp_pattern_rule_enabled_type (enabled, sensitivity_type)`：加速啟動與熱重載讀取啟用規則及依機敏大類檢索。
* `idx_dlp_pattern_rule_region_cat (region, category)`：加速依區域與分類管理篩選。

**`region` 與 `category` 雙維度區分原則**：

* **`region`（地理法規適用性）**：`GLOBAL` 代表**不限國家的全球通用規則**（除雲端憑證外，也涵蓋 `EMAIL`、`CREDIT_CARD`、`INTERNAL_IP`、`CONNECTION_STRING`）；其餘（`TW`、`JP`、`EU`、`US` 等）代表特定國家／地區的**在地化規則**。
* **`category`（資安業務領域）**：區分是否為雲端憑證（`CLOUD_SECRET`）、個人識別資料（`PII`）、金融財務資料（`FINANCE`）或系統基礎設施（`INFRA`）。例如：`GLOBAL_EMAIL` 為 `GLOBAL + PII`、`CLOUD_DEFAULT_API_KEY` 為 `GLOBAL + CLOUD_SECRET`、`TW_NATIONAL_ID` 為 `TW + PII`。

### 3.4 `DictionaryKeywordEntity`（對應表：`dlp_dictionary_keyword`，P3-12 新增）
**用途**：L1 敏感詞典（Aho-Corasick 自動機）持久化詞庫，啟動時由 `DlpDefaultDictionaryInitializer`（`@Order(16)`）冪等預載 `DlpDictionaryProperties` 中的 10 個內建機密標記（`builtIn = true`），並開放透過 `/api/v1/dlp/dictionary-keywords` 免重啟新增、調分、停用與刪除自訂專案代號或黑名單。詳見 [policy-override-and-dictionary-db-design.md](./policy-override-and-dictionary-db-design.md)。

| 欄位名稱（Java / DB） | 型別 | 必填 | 說明 |
| :--- | :--- | :---: | :--- |
| `keywordId` / `keyword_id` | `String` (PK, `64`) | ✅ | 詞彙唯一主鍵（內建詞採固定可讀 ID 如 `dict-top-secret-zh`，自訂詞為 `dict-<UUID>`） |
| `keyword` / `keyword` | `String` (`128`) | ✅ | 原始顯示詞彙（如 `極機密`、`Project-Orion`、`STRICTLY CONFIDENTIAL`） |
| `normalizedKeyword` / `normalized_keyword` | `String` (UK, `128`) | ✅ | 去首尾空白並轉小寫後之唯一正規化鍵（防重複建立不同大小寫之相同詞彙） |
| `category` / `category` | `String` (`32`) | ✅ | 詞彙業務分類（如 `CLASSIFICATION`、`PROJECT_CODE`、`BLACKLIST`） |
| `confidenceScore` / `confidence_score` | `double` | ✅ | 命中該詞彙時之信心分數（0.0 ~ 1.0） |
| `description` / `description` | `String` (`256`) | - | 詞彙用途與維護說明 |
| `builtIn` / `built_in` | `boolean` | ✅ | 是否為系統啟動預載之內建詞彙（內建詞可停用或調分，禁止硬刪除） |
| `enabled` / `enabled` | `boolean` | ✅ | 全域啟停開關（異動後立即觸發 `AhoCorasickDictionaryEngine` 無鎖熱重載） |
| `createdAt` / `created_at` | `Instant` | ✅ | 建立時間（UTC，`updatable = false`） |
| `updatedAt` / `updated_at` | `Instant` | ✅ | 最後更新時間（UTC） |

**已定義索引**：

* `uk_dlp_dictionary_normalized_keyword (normalized_keyword)`：確保不分大小寫之詞彙全域唯一。
* `idx_dlp_dictionary_enabled_category (enabled, category)`：加速熱重載讀取啟用詞彙與依分類管理查詢。

---

## 4. Inspection 持久化模型設計（掃描稽核紀錄）

### 4.1 `InspectionAuditEntity`（對應表：`dlp_inspection_audit`）
**用途**：記錄單次掃描事件的總覽與處置結果，用於資安事件追蹤（搭配 `traceId`）、外洩趨勢儀表板與合規報表。

| 欄位名稱（Java / DB） | 型別 | 必填 | 說明 |
| :--- | :--- | :---: | :--- |
| `inspectionId` / `inspection_id` | `String` (PK) | ✅ | 單次掃描唯一識別碼 |
| `traceId` / `trace_id` | `String` | - | 外部呼叫請求追蹤識別碼（跨系統排障關聯） |
| `policyId` / `policy_id` | `String` (FK) | ✅ | 本次套用之策略識別碼 |
| `channel` / `channel` | `String` | ✅ | 輸入管道代碼（`TEXT` / `DOCUMENT` / `API_PAYLOAD` / `AI_PROMPT`） |
| `detectedMimeType` / `detected_mime_type` | `String` | ✅ | 真實檔案 MIME 類型（純文字為 `text/plain`） |
| `dispositionAction` / `disposition_action` | `String` | ✅ | 最終處置動作（`ALLOW` / `AUDIT` / `MASK` / `DELEGATE_ENCRYPT` / `BLOCK`） |
| `highestScore` / `highest_score` | `double` | ✅ | 本次掃描最高信心分數 |
| `findingCount` / `finding_count` | `int` | ✅ | 命中機敏資料總筆數 |
| `detectedTypes` / `detected_types` | `List<String>` (JSON) | - | 命中機敏分類摘要清單 |
| `inspectedAt` / `inspected_at` | `Instant` | ✅ | 掃描完成時間（UTC） |

**已定義索引**：

* `idx_dlp_audit_inspected_at (inspected_at)`：支援依時間區間查詢與資料保留期（Retention）清理／分區。
* `idx_dlp_audit_trace_id (trace_id)`：支援依外部請求追蹤碼快速定位掃描事件。
* `idx_dlp_audit_action_time (disposition_action, inspected_at)`：加速查詢阻斷（`BLOCK`）或告警（`AUDIT`）事件。

### 4.2 `InspectionFindingEntity`（對應表：`dlp_inspection_finding`）
**用途**：記錄單次掃描內每一筆命中的細部證據與分數，供資安人員檢視是哪一個偵測器（如 `pattern-re2j`、`dictionary-aho-corasick`、`edm-bloom-filter`）觸發，進而持續調整規則降低誤報。

| 欄位名稱（Java / DB） | 型別 | 必填 | 說明 |
| :--- | :--- | :---: | :--- |
| `findingId` / `finding_id` | `String` (PK) | ✅ | 單筆命中明細唯一識別碼 |
| `inspectionId` / `inspection_id` | `String` (FK) | ✅ | 所屬掃描檢查識別碼（關聯 `dlp_inspection_audit.inspection_id`） |
| `sensitivityType` / `sensitivity_type` | `String` | ✅ | 命中的機敏資料分類代碼 |
| `startIndex` / `start_index` | `int` | ✅ | 命中區間起始字元位置（含） |
| `endIndex` / `end_index` | `int` | ✅ | 命中區間結束字元位置（不含） |
| `confidenceScore` / `confidence_score` | `double` | ✅ | 本筆命中的綜合信心分數（0.0 ~ 1.0） |
| `detectorName` / `detector_name` | `String` | ✅ | 偵測器識別名稱（如 `pattern-re2j`、`dictionary-aho-corasick`、`edm-bloom-filter`） |
| `maskedSnippet` / `masked_snippet` | `String` | ✅ | **已不可逆遮罩之簡短證據片段**（如 `TW_NATIONAL_ID:A12****789`） |
| `createdAt` / `created_at` | `Instant` | ✅ | 建立時間（UTC） |

**已定義索引**：

* `idx_dlp_finding_inspection_id (inspection_id)`：依主表檢查識別碼快速載入所有命中明細。
* `idx_dlp_finding_type_detector (sensitivity_type, detector_name)`：統計各機敏分類與偵測器的命中分佈。

---

## 5. 資安隱私與架構邊界約束

1. **零明文落盤原則（Zero-Plaintext Guarantee）**
   * `InspectionAuditEntity` 與 `InspectionFindingEntity` **絕不設計儲存「原始輸入全文」或「未遮罩機敏明文」的欄位**。
   * `maskedSnippet` 必須在寫入持久化層之前，由 `infrastructure/adapter` 層協調 `DataMaskingEngine` 完成不可逆遮罩處理。
2. **稽核資料保留與寫入效能考量**
   * `dlp_inspection_audit` 與 `dlp_inspection_finding` 屬於高頻追加寫入（Append-only）資料表；正式環境建議依 `inspected_at` 建立月／日分區（Partitioning），並搭配資料保留政策定期歸檔清理。
   * 預設僅對非 `ALLOW` 事件寫入稽核表，避免大量正常流量稀釋資安事件。
3. **充血模型設計（Rich Entity Model）與封裝約束**
   * 6 個持久化實體皆採 **充血模型**：移除全部公開 Setter（僅保留 `protected` 無參數建構子予 JPA 使用），所有建立動作透過靜態工廠方法（`create` / `record`）強制檢核不變條件，所有集合／Map Getter 一律回傳唯讀視圖。
   * `PolicyEntity` 內聚策略設定更新、啟停與預設狀態一致性維護、機敏分類增減及三段式處置決策（`decideDisposition`）。
   * `PolicyRuleEntity` 內聚評分權重調校、上下文關鍵字維護及三段式防誤報計分公式（`calculateScore`）。
   * `PatternRuleEntity` 內聚規則建立與 `updateDefinition()` 行為方法，強制檢核三段分數 `[0.0, 1.0]`、大寫正規化代碼與關鍵字去重，且更新時恆定保護原始 `ruleId`、`ruleCode`、`builtIn` 與 `createdAt`。
   * `DictionaryKeywordEntity` 內聚詞彙正規化鍵計算、`updateDefinition()` 行為方法與信心分數 `[0.0, 1.0]` 檢核，恆定保護原始 `keywordId`、`keyword`、`normalizedKeyword`、`builtIn` 與 `createdAt`。
   * `InspectionAuditEntity` 與 `InspectionFindingEntity` 採不可變（Append-only）設計，禁止事後篡改歷史稽核紀錄，並內聚風險查詢語意（`isBlocked`、`requiresAuditAttention`、`spanLength`、`meetsThreshold`）。
4. **跨資料庫可攜性與 H2 本地驗證配置**
   * 本專案目前導入 **Spring Data JPA** 搭配 **H2 嵌入式記憶體資料庫**（`jdbc:h2:mem:testdb`）進行快速本地開發與驗證，並開啟 `/h2-console` 便於本機檢視 6 張資料表。
   * 透過兩個零框架依賴的標準 JPA `AttributeConverter` 序列化半結構化欄位：
     * `StringListJsonConverter`：`List<String>` ↔ JSON 陣列（用於 `enabled_sensitivity_types`、`context_keywords`、`detected_types`）。
     * `StringObjectMapJsonConverter`：`Map<String, Object>` ↔ JSON 物件（用於 `dlp_pattern_rule.validator_config`）。
   * 兩者皆不綁定特定資料庫私有 JSON 型別，未來切換至 PostgreSQL 或 MySQL 時僅需替換 Driver 與 Datasource 設定，**完全不影響 `application` 層與所有 Outbound Port 合約**。
