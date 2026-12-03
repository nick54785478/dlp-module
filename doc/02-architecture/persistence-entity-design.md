# 持久化實體（Persistence Entity）設計規格書

> 本文件說明基礎設施層 `infrastructure/persistence/policy`、`infrastructure/persistence/rule`、`infrastructure/persistence/audit` 與 `infrastructure/persistence/finding` 四組持久化 Entity 的**定位、核心用途、資料模型關聯（ERD）、欄位規格**與**資安隱私約束**。

---

## 1. 四個 Entity 的定位與核心用途

在六角形架構下，這四個 Entity 屬於 **Infrastructure Layer 內部持久化模型**，僅供 `repository/` 與 `adapter/` 使用，嚴禁直接暴露至 `application.port.out` 或表現層。

| 模組目錄 | JPA Entity 類別 | Spring Data Repository | 對應資料表 | 對接 Outbound Port | 核心用途 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `persistence/policy` | `PolicyEntity` | `PolicyJpaRepository` | `dlp_policy` | `PolicyRepositoryPort` | **防護策略主表持久化**：儲存不同業務管道的防護策略、啟用的機敏分類、三段風險閾值與遮罩模式。 |
| `persistence/rule` | `PolicyRuleEntity` | `PolicyRuleJpaRepository` | `dlp_policy_rule` | `PolicyRepositoryPort` | **策略規則明細持久化**：獨立保存各機敏類型的評分與上下文加權參數（僅以 `policyId` 邏輯關聯，不綁定 JPA 關聯），支援動態調校誤報參數。 |
| `persistence/audit` | `InspectionAuditEntity` | `InspectionAuditJpaRepository` | `dlp_inspection_audit` | `AuditRecorderPort` | **掃描稽核主表持久化**：保存每一次掃描的處置摘要、追蹤識別碼與風險分數，供事後資安稽核舉證與事件追溯。 |
| `persistence/finding` | `InspectionFindingEntity` | `InspectionFindingJpaRepository` | `dlp_inspection_finding` | `AuditRecorderPort` | **機敏命中明細持久化**：獨立保存每筆命中的偵測器來源、區間與已遮罩證據片段（僅以 `inspectionId` 邏輯關聯，不綁定 JPA 關聯），供誤報分析與規則調優。 |

### 1.1 白話理解：為什麼要分成這 4 張表？

可以把 DLP 想像成一個**「機場安檢站」**，這 4 張表分為兩大陣營——**2 張「檢查前要看的規則手冊」** 與 **2 張「檢查後要留的通報紀錄」**：

* **檢查前讀取（規則庫）**
  1. **`PolicyEntity`（`dlp_policy`）＝ 安檢站總則手冊**：不同入口嚴格度不同（例如外部 AI 對話要嚴格阻斷、內網系統只需打碼或觀察），用來保存每套策略的總開關、要查哪些機敏分類、三段門檻（`audit / mask / block`）與打碼方式。
  2. **`PolicyRuleEntity`（`dlp_policy_rule`）＝ 總則底下的單項計分細則**：不同業務對誤報容忍度與慣用關鍵字不同（例如某部門想調低統編基礎分、或新增專屬上下文詞彙）。拆成獨立細則表後，每套策略底下的每種機敏分類都能各自微調分數與關鍵字，避免把所有細部設定全塞進主表形成難以維護的巨型 JSON。
* **檢查後寫入（稽核庫，只新增不修改）**
  3. **`InspectionAuditEntity`（`dlp_inspection_audit`）＝ 安檢通報主單（一次掃描 ＝ 1 筆）**：類比「訂單主檔」，僅記錄非放行（非 `ALLOW`）事件之總覽（追蹤碼 `traceId`、套用策略、來源管道、最高分、命中總數、最終處置動作），方便快速查詢事件列表與資安統計報表。
  4. **`InspectionFindingEntity`（`dlp_inspection_finding`）＝ 違禁品明細（抓到 1 處機敏 ＝ 1 筆）**：一次掃描可能同時抓到多處機敏資料（例如同時含身分證、信用卡與 API Key）。明細表逐筆記錄每個命中的分類、文字起訖位置、個別分數、觸發偵測器與**已去敏的證據片段**，供排查誤報與規則歸因，同時絕不存原始明文以防二次外洩。

### 1.2 實例串聯：一次掃描會如何讀寫這 4 張表？

假設待檢文字為 `"客戶 A123456789，卡號 4532-0151-1283-0366"`：

1. **讀 `dlp_policy`（1 筆）**：取得套用策略的啟用分類（身分證、信用卡）與三段門檻（`0.4 / 0.7 / 0.9`）。
2. **讀 `dlp_policy_rule`（N 筆，動態覆寫規則用）**：取得身分證與信用卡各自的基礎分、校驗加分與上下文關鍵字權重。
3. **寫 `dlp_inspection_audit`（1 筆）**：記錄本次請求共抓到 `2` 筆機敏資料、最高分 `1.0`、最終處置 `BLOCK`。
4. **寫 `dlp_inspection_finding`（2 筆）**：
   * 明細 1：`TW_NATIONAL_ID`、位置 `[3, 13)`、分數 `0.8`、偵測器 `pattern-re2j`、去敏證據 `TW_NATIONAL_ID:A12****789`
   * 明細 2：`CREDIT_CARD`、位置 `[17, 36)`、分數 `1.0`、偵測器 `pattern-re2j`、去敏證據 `CREDIT_CARD:4532***********0366`

---

## 2. 實體關聯圖（ERD）

```mermaid
erDiagram
    dlp_policy ||--o{ dlp_policy_rule : "has rules"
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

---

## 3. Policy 持久化模型設計（防護策略）

### 3.1 `PolicyEntity`（對應表：`dlp_policy`）
**用途**：定義一套完整的 DLP 防護策略主檔，控制要檢查哪些機敏類型、分數達多少觸發告警／遮罩／阻斷，以及採用哪種不可逆遮罩模式。

| 欄位名稱（Java / DB） | 型別 | 必填 | 說明 |
| :--- | :--- | :---: | :--- |
| `policyId` / `policy_id` | `String` (PK) | ✅ | 策略唯一識別碼 |
| `name` / `name` | `String` (UK) | ✅ | 策略名稱（如 `default-api-dlp`、`strict-ai-prompt`） |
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

**建議索引**：
* `UK_dlp_policy_name (name)`：確保策略名稱唯一。
* `IDX_dlp_policy_enabled_default (enabled, default_policy)`：加速查詢系統預設啟用策略。

### 3.2 `PolicyRuleEntity`（對應表：`dlp_policy_rule`）
**用途**：細粒度覆寫三段式防誤報評分參數（基礎分、演算法驗證加分、上下文關鍵字與加分），讓不同業務線能針對高誤報規則微調，不需改程式碼。

| 欄位名稱（Java / DB） | 型別 | 必填 | 說明 |
| :--- | :--- | :---: | :--- |
| `ruleId` / `rule_id` | `String` (PK) | ✅ | 規則唯一識別碼 |
| `policyId` / `policy_id` | `String` (FK) | ✅ | 所屬策略識別碼（關聯 `dlp_policy.policy_id`） |
| `sensitivityType` / `sensitivity_type` | `String` | ✅ | 對應之機敏資料分類代碼 |
| `enabled` / `enabled` | `boolean` | ✅ | 單條規則啟停開關 |
| `baseScore` / `base_score` | `double` | ✅ | 格式初篩命中基礎分數 |
| `validationBoostScore` / `validation_boost_score` | `double` | ✅ | 檢核碼／Luhn／資訊熵通過加權分數 |
| `contextKeywords` / `context_keywords` | `List<String>` (JSON) | - | 上下文視窗關聯關鍵字（如「身分證」、「統編」） |
| `contextBoostScore` / `context_boost_score` | `double` | ✅ | 命中上下文關鍵字加權分數 |
| `createdAt` / `created_at` | `Instant` | ✅ | 建立時間（UTC） |
| `updatedAt` / `updated_at` | `Instant` | ✅ | 最後更新時間（UTC） |

**建議索引**：
* `UK_dlp_policy_rule_policy_type (policy_id, sensitivity_type)`：確保同一策略下每種機敏分類僅有一筆覆寫規則。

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

**建議索引**：
* `IDX_dlp_audit_inspected_at (inspected_at)`：支援依時間區間查詢與資料保留期（Retention）清理／分區。
* `IDX_dlp_audit_trace_id (trace_id)`：支援依外部請求追蹤碼快速定位掃描事件。
* `IDX_dlp_audit_action_time (disposition_action, inspected_at)`：加速查詢阻斷（`BLOCK`）或告警（`AUDIT`）事件。

### 4.2 `InspectionFindingEntity`（對應表：`dlp_inspection_finding`）
**用途**：記錄單次掃描內每一筆命中的細部證據與分數，供資安人員檢視是哪一個偵測器（如 `pattern-re2j`、`dict-ahocorasick`、`ner-gliner`）觸發，進而持續調整規則降低誤報。

| 欄位名稱（Java / DB） | 型別 | 必填 | 說明 |
| :--- | :--- | :---: | :--- |
| `findingId` / `finding_id` | `String` (PK) | ✅ | 單筆命中明細唯一識別碼 |
| `inspectionId` / `inspection_id` | `String` (FK) | ✅ | 所屬掃描檢查識別碼（關聯 `dlp_inspection_audit.inspection_id`） |
| `sensitivityType` / `sensitivity_type` | `String` | ✅ | 命中的機敏資料分類代碼 |
| `startIndex` / `start_index` | `int` | ✅ | 命中區間起始字元位置（含） |
| `endIndex` / `end_index` | `int` | ✅ | 命中區間結束字元位置（不含） |
| `confidenceScore` / `confidence_score` | `double` | ✅ | 本筆命中的綜合信心分數（0.0 ~ 1.0） |
| `detectorName` / `detector_name` | `String` | ✅ | 偵測器識別名稱（便於誤報歸因） |
| `maskedSnippet` / `masked_snippet` | `String` | ✅ | **已不可逆遮罩之簡短證據片段**（如 `身分證：A12****789`） |
| `createdAt` / `created_at` | `Instant` | ✅ | 建立時間（UTC） |

**建議索引**：
* `IDX_dlp_finding_inspection_id (inspection_id)`：依主表檢查識別碼快速載入所有命中明細。
* `IDX_dlp_finding_type_detector (sensitivity_type, detector_name)`：統計各機敏分類與偵測器的命中分佈。

---

## 5. 資安隱私與架構邊界約束

1. **零明文落盤原則（Zero-Plaintext Guarantee）**
   * `InspectionAuditEntity` 與 `InspectionFindingEntity` **絕不設計儲存「原始輸入全文」或「未遮罩機敏明文」的欄位**。
   * `maskedSnippet` 必須在寫入持久化層之前，經由 `DataMaskerPort` 完成不可逆遮罩處理。
2. **稽核資料保留與寫入效能考量**
   * `dlp_inspection_audit` 與 `dlp_inspection_finding` 屬於高頻追加寫入（Append-only）資料表；正式環境建議依 `inspected_at` 建立月／日分區（Partitioning），並搭配資料保留政策定期歸檔清理。
   * 若高流量情境僅需記錄異常事件，可設定策略只對非 `ALLOW` 的事件落盤。
3. **充血模型設計（Rich Entity Model）與封裝約束**
   * 4 個持久化實體皆採 **充血模型**：移除全部公開 Setter（僅保留 `protected` 無參數建構子予 JPA 使用），所有建立動作透過靜態工廠方法（`create` / `record`）強制檢核不變條件，所有集合 Getter 一律回傳唯讀清單。
   * `PolicyEntity` 內聚策略設定更新、啟停與預設狀態一致性維護、機敏分類增減及三段式處置決策（`decideDisposition`）。
   * `PolicyRuleEntity` 內聚評分權重調校、上下文關鍵字維護及三段式防誤報計分公式（`calculateScore`）。
   * `InspectionAuditEntity` 與 `InspectionFindingEntity` 採不可變（Append-only）設計，禁止事後篡改歷史稽核紀錄，並內聚風險查詢語意（`isBlocked`、`requiresAuditAttention`、`spanLength`、`meetsThreshold`）。
4. **跨資料庫可攜性與 H2 本地驗證配置**
   * 本專案目前導入 **Spring Data JPA** 搭配 **H2 嵌入式記憶體資料庫**（`jdbc:h2:mem:dlp`）進行快速本地開發與驗證，並開啟 `/h2-console` 便於本機檢視資料表。
   * 清單欄位（`enabled_sensitivity_types`、`context_keywords`、`detected_types`）透過標準 JPA 轉換器 `StringListJsonConverter` 序列化為 JSON 陣列字串儲存，不綁定特定資料庫的私有 JSON 型別，未來切換至 PostgreSQL 或 MySQL 時僅需替換 Driver 與 Datasource 設定，**完全不影響 `application` 層與所有 Outbound Port 合約**。
