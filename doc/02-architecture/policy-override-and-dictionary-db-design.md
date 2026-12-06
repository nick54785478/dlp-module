# 策略級規則覆寫與敏感詞典資料庫化（P3-12）架構與實作設計書

> **對應排程**：**P3-12**（緊接於 P3-11 可自訂正則規則庫之後，詳見 [implementation-roadmap.md](../01-overview/implementation-roadmap.md) 與 [backlog.md](../01-overview/backlog.md)）  
> **設計目標**：打通 L1 規則治理的最後兩塊免發版能力——① 讓既有 `dlp_policy_rule`（`PolicyRuleEntity`）策略級微調於掃描期正式生效；② 將 P1-6 Aho-Corasick 敏感詞典從靜態 `application.yml` 升級為資料庫持久化（`dlp_dictionary_keyword`）＋背景重建 `Trie` 無鎖熱重載。

---

## 1. 現況痛點與升級價值

完成 P3-11 後，全域 L1 正則規則已可透過 `/api/v1/dlp/pattern-rules` 免發版動態擴充，但實務治理仍存在兩項缺口：

| 維度 | 現行狀態（P0～P3-11） | P3-12 升級後能力 |
| :--- | :--- | :--- |
| **策略級計分微調（`dlp_policy_rule`）** | `PolicyRuleEntity` 與預載資料已存在於 H2，但掃描管線尚未讀取套用，也無管理 API | 各業務策略可獨立覆寫特定 `SensitivityType` 之三段分數、上下文關鍵字或單項停用，**不影響其他策略**，且異動即時生效 |
| **L1 敏感詞典（Aho-Corasick）** | 關鍵字僅於啟動期由 `application.yml` 編譯一次；新增併購代號或機密專案名稱須重啟服務 | 詞彙持久化至 `dlp_dictionary_keyword`（自動預載現有 10 個預設詞），透過 REST API 增刪改後於背景重建 `Trie` 並以 **`AtomicReference` 無鎖原子熱切換** |

---

## 2. 子項目 A：策略級規則覆寫生效（`PolicyRuleEntity` 接入管線）

### 2.1 與全域規則庫（`dlp_pattern_rule`）的覆寫優先序

系統維持兩張表的清晰職責邊界，掃描期採 **「策略覆寫優先，未覆寫則回退全域預設」** 原則：

```mermaid
flowchart LR
    P["套用策略 policyId\n(dlp_policy)"] --> OVR["讀取該策略之覆寫表\nMap&lt;SensitivityType, PolicyRuleOverride&gt;\n(dlp_policy_rule)"]
    OVR --> CHK{"針對當前大類 T\n是否存在策略覆寫?"}
    CHK -- "否" --> GLOBAL["沿用 dlp_pattern_rule 全域預設\n(base / validation / context / keywords)"]
    CHK -- "是，且 enabled = false" --> SKIP["於本策略下略過大類 T 掃描"]
    CHK -- "是，且 enabled = true" --> APPLY["覆寫大類 T 下規則之三段分數\n• contextKeywords 非空 → 採用策略關鍵字\n• contextKeywords 為空 → 沿用全域關鍵字"]
    GLOBAL --> SCORE["計算綜合信心分數 → 進入階段四決策"]
    APPLY --> SCORE
```

#### 明確覆寫語意規則（零歧義）
1. **唯一定位鍵**：`dlp_policy_rule` 已有唯一約束 `uk_dlp_policy_rule_policy_type (policy_id, sensitivity_type)`，每一套策略對單一 `SensitivityType` 至多有一筆覆寫設定。
2. **單項停用（`enabled = false`）**：若策略覆寫將某分類設為停用，該次掃描即跳過該分類之正則偵測（不影響全域規則庫與其他策略）。
3. **三段分數覆寫**：覆寫該分類命中規則的 `baseScore`、`validationBoostScore` 與 `contextBoostScore`（仍經 `Math.min(1.0, Math.round(score * 1000.0) / 1000.0)` 封頂）。
4. **上下文關鍵字語意**：
   * 若覆寫規則的 `contextKeywords` **非空** → 以策略自訂關鍵字取代全域預設關鍵字（讓客服或特定業務可移除易誤報字眼或加入部門專有術語）。
   * 若覆寫規則的 `contextKeywords` **為空清單 `[]`** → 僅覆寫三段分數、沿用全域規則預設關鍵字（避免僅想調分數卻不小心把關鍵字清空）。
5. **零重編譯開銷**：策略覆寫**不更動 RE2/J 正則樣式**，因此掃描期僅於記憶體內以 $O(1)$ `Map.get(type)` 套用覆寫參數，維持毫秒級效能。

### 2.2 Port 與引擎契約擴充（向後相容）

* **Application 層新增純資料載體 DTO**：
  * `PolicyRuleOverrideGottenResult`（`ruleId`, `policyId`, `sensitivityType`, `enabled`, `baseScore`, `validationBoostScore`, `contextBoostScore`, `contextKeywords`, `updatedAt`）
* **`PatternDetectorPort` 向後相容擴充**：
  ```java
  // 既有方法保留為 default，自動委派至無覆寫版本（既有測試與呼叫端零破壞）
  default List<DetectionFindingGottenResult> detect(String content, Set<SensitivityType> enabledTypes) {
      return detect(content, enabledTypes, Map.of());
  }

  // P3-12 新增：傳入本次套用策略之細粒度分數／關鍵字覆寫表
  List<DetectionFindingGottenResult> detect(
          String content,
          Set<SensitivityType> enabledTypes,
          Map<SensitivityType, PolicyRuleOverrideGottenResult> policyOverrides
  );
  ```
* **`InspectTextCommandService.runLayeredDetection()` 串接**：
  * 依 `policy.policyId()` 透過 `PolicyRuleRepositoryPort.findByPolicyId(policy.policyId())` 載入該策略之覆寫規則並轉為 `Map<SensitivityType, PolicyRuleOverrideGottenResult>`，傳入 `patternDetectorPort.detect(content, enabledTypes, overrides)`。
  * *(效能優化)* `PolicyRuleRepositoryAdapter` 可內建以 `policyId` 為鍵的輕量 `ConcurrentHashMap` 快取，於 `save()` / `delete()` 時立即淘汰對應 `policyId` 快取項目，達成掃描期零重複 DB 查詢。

### 2.3 策略覆寫管理 API（附屬於策略路徑下）

因覆寫規則隸屬於指定策略且 `(policyId, sensitivityType)` 唯一，採 REST 子資源與冪等 Upsert 設計最直覺：

| HTTP 方法與路徑 | 對應 UseCase | 行為說明 |
| :--- | :--- | :--- |
| **`PUT /api/v1/dlp/policies/{policyId}/rules/{sensitivityType}`** | `UpsertPolicyRuleUseCase` | 驗證策略存在後，新增或更新該策略下指定機敏大類的三段分數、上下文關鍵字與啟停狀態（冪等，回傳 `200 OK`） |
| **`GET /api/v1/dlp/policies/{policyId}/rules`** | `ListPolicyRuleUseCase` | 查詢指定策略目前設定的所有規則覆寫明細 |
| **`DELETE /api/v1/dlp/policies/{policyId}/rules/{sensitivityType}`** | `DeletePolicyRuleUseCase` | 移除該策略對指定機敏大類的覆寫設定，立即恢復沿用全域 `dlp_pattern_rule` 預設值（回傳 `204 No Content`） |

---

## 3. 子項目 B：敏感詞典資料庫化與無鎖熱重載（`DictionaryKeywordEntity`）

### 3.1 新增第 6 張持久化資料表：`dlp_dictionary_keyword`

* **套件位置**：`com.dlp.infrastructure.persistence.dictionary.{entity, repository}`（嚴守 `N + Entity` 命名與充血模型設計，無公開 Setter）。
* **資料表名稱**：`dlp_dictionary_keyword`

| 欄位名稱（Java / DB） | Java 型別 | 限制 | 說明 |
| :--- | :--- | :---: | :--- |
| `keywordId` / `keyword_id` | `String` | PK, `64` | 詞彙唯一識別碼（預設詞採固定可讀 ID 如 `dict-top-secret-zh`，自訂詞為 `dict-<UUID>`） |
| `keyword` / `keyword` | `String` | NOT NULL, `128` | 原始顯示詞彙（如 `極機密`、`Project-Apollo`、`STRICTLY CONFIDENTIAL`） |
| `normalizedKeyword` / `normalized_keyword` | `String` | UNIQUE, NOT NULL, `128` | 去首尾空白並轉小寫後之唯一鍵（防止重複建立 `Confidential` 與 `CONFIDENTIAL`） |
| `category` / `category` | `String` | NOT NULL, `32` | 詞彙業務分類（如 `CLASSIFICATION` 機密等級、`PROJECT_CODE` 專案代號、`BLACKLIST` 黑名單） |
| `confidenceScore` / `confidence_score` | `double` | NOT NULL | 命中時賦予之信心分數（`0.0 ~ 1.0`，一般敏感詞預設 `0.75`、極機密詞 `0.95`） |
| `description` / `description` | `String` | `256` | 詞彙用途與維護說明（選填） |
| `builtIn` / `built_in` | `boolean` | NOT NULL | 是否為啟動自設定預載之內建詞彙（內建詞可停用或調分，禁止硬刪除） |
| `enabled` / `enabled` | `boolean` | NOT NULL | 全域啟停開關（改為 `false` 立即從線上 `Trie` 快照移除） |
| `createdAt` / `created_at` | `Instant` | NOT NULL | 建立時間（UTC，`updatable = false`） |
| `updatedAt` / `updated_at` | `Instant` | NOT NULL | 最後異動時間（UTC） |

**建議索引**：
* `uk_dlp_dictionary_normalized_keyword (normalized_keyword)`：不分大小寫防重複詞彙。
* `idx_dlp_dictionary_enabled_category (enabled, category)`：加速熱重載讀取啟用詞彙與依分類管理查詢。

### 3.2 `AhoCorasickDictionaryEngine` 無鎖 Copy-on-Write 熱重載升級

與 P3-11 `Re2jPatternDetectionEngine` 與 P2-9 `BloomFilterEdmEngine` 採用完全一致的無鎖快照模式：

```mermaid
flowchart LR
    subgraph Admin["詞典管理路徑（寫入即重載）"]
        API["POST / PUT / DELETE\n/api/v1/dlp/dictionary-keywords"] --> SVC["DictionaryKeywordCommandService"]
        SVC --> DB[("dlp_dictionary_keyword")]
        DB --> REL["DictionaryKeywordReloaderPort.reload()"]
        REL --> BUILD["背景建構新 Trie (ignoreCase + ignoreOverlaps)\n與不可變 keywordScores Map"]
    end

    subgraph Runtime["高併發掃描路徑（零鎖競爭）"]
        SNAP["AtomicReference&lt;DictionarySnapshot&gt;"]
        SCAN["AhoCorasickDictionaryEngine.scan()"] --> SNAP
    end

    BUILD -. "snapshotRef.set(newSnapshot) 原子切換" .-> SNAP
```

#### 關鍵實作細節
1. **不可變快照記錄**：`private record DictionarySnapshot(Trie trie, Map<String, Double> keywordScores)`，由 `AtomicReference<DictionarySnapshot> snapshotRef` 持有。
2. **啟動冪等預載（`DlpDefaultDictionaryInitializer`，`@Order(16)`）**：
   * 讀取 `DlpDictionaryProperties`（涵蓋 `application.yml` 既有的 5 個一般詞 `0.75` 與 5 個極機密詞 `0.95`，以及任何維運透過 YAML 附加的詞彙），依 `normalizedKeyword` 冪等寫入 `dlp_dictionary_keyword`（不覆寫已存在資料）。
   * 寫入完成後，從 DB 讀取全部 `enabled = true` 的詞彙，呼叫 `DictionaryKeywordReloaderPort.reload(...)` 刷新線上 `Trie` 快照並輸出啟動摘要日誌：`[DLP-DICTIONARY] Default dictionary initialization completed: newlySeeded=..., activeLoaded=...`。
3. **向後相容**：保留既有建構子與 `dlp.dictionary.enabled` 全域總開關，確保既有 `AhoCorasickDictionaryEngineTests` 與 `InspectDocumentUseCaseTests` 零中斷。

### 3.3 敏感詞典管理 API（`/api/v1/dlp/dictionary-keywords`）

| HTTP 方法與路徑 | 對應 UseCase | 行為說明 |
| :--- | :--- | :--- |
| **`POST /api/v1/dlp/dictionary-keywords`** | `CreateDictionaryKeywordUseCase` | 新增自訂敏感詞彙與風險分數，驗證不分大小寫唯一性後持久化並立即重建 `Trie` 熱重載（`201 Created`） |
| **`PUT /api/v1/dlp/dictionary-keywords/{keywordId}`** | `UpdateDictionaryKeywordUseCase` | 更新詞彙分類、信心分數、說明或啟停狀態（含內建詞調分／停用），立即熱重載生效（`200 OK`） |
| **`GET /api/v1/dlp/dictionary-keywords/{keywordId}`** | `GetDictionaryKeywordUseCase` | 查詢單筆敏感詞彙明細（`200 OK` / `404`） |
| **`GET /api/v1/dlp/dictionary-keywords?enabledOnly=&category=&keyword=`** | `ListDictionaryKeywordUseCase` | 依啟用狀態、分類與關鍵字模糊檢索詞典清單（`200 OK`） |
| **`DELETE /api/v1/dlp/dictionary-keywords/{keywordId}`** | `DeleteDictionaryKeywordUseCase` | 刪除自訂詞彙並立即熱重載；若嘗試刪除 `builtIn = true` 內建詞則拒絕並回傳 `400 Bad Request`（建議改以 `PUT` 停用） |

---

## 4. 預計新增／調整之六角形架構元件

```text
src/main/java/com/dlp/
├── application/
│   ├── port/in/
│   │   ├── UpsertPolicyRuleUseCase.java                 # [新增] 策略覆寫規則 Upsert
│   │   ├── ListPolicyRuleUseCase.java                   # [新增] 策略覆寫規則清單查詢
│   │   ├── DeletePolicyRuleUseCase.java                 # [新增] 移除策略覆寫規則
│   │   ├── CreateDictionaryKeywordUseCase.java          # [新增] 新增敏感詞彙
│   │   ├── UpdateDictionaryKeywordUseCase.java          # [新增] 更新／停用敏感詞彙
│   │   ├── GetDictionaryKeywordUseCase.java             # [新增] 查詢單筆敏感詞彙
│   │   ├── ListDictionaryKeywordUseCase.java            # [新增] 檢索敏感詞典清單
│   │   └── DeleteDictionaryKeywordUseCase.java          # [新增] 刪除自訂敏感詞彙
│   ├── port/out/
│   │   ├── PolicyRuleRepositoryPort.java                # [新增] 策略覆寫規則持久化埠
│   │   ├── DictionaryKeywordRepositoryPort.java         # [新增] 敏感詞典持久化埠
│   │   ├── DictionaryKeywordReloaderPort.java           # [新增] 敏感詞典 Trie 熱重載埠
│   │   └── PatternDetectorPort.java                     # [擴充] 支援傳入策略覆寫 Map（保留相容 default）
│   └── service/
│       ├── PolicyRuleCommandService.java / QueryService # [新增] 策略覆寫 CQRS 服務
│       ├── DictionaryKeywordCommandService.java / QueryService # [新增] 敏感詞典 CQRS 服務
│       └── InspectTextCommandService.java               # [更新] 掃描期載入策略覆寫傳入 L1 PatternDetectorPort
├── infrastructure/
│   ├── persistence/dictionary/{entity, repository}/     # [新增] DictionaryKeywordEntity & JpaRepository
│   ├── engine/detection/
│   │   ├── pattern/Re2jPatternDetectionEngine.java      # [擴充] scan() 支援策略級分數與關鍵字覆寫
│   │   └── dictionary/AhoCorasickDictionaryEngine.java  # [升級] AtomicReference<DictionarySnapshot> + reload()
│   └── adapter/
│       ├── PolicyRuleRepositoryAdapter.java             # [新增] 含輕量策略覆寫快取與寫入失效
│       ├── DictionaryKeywordRepositoryAdapter.java      # [新增]
│       ├── DictionaryKeywordReloaderAdapter.java        # [新增]
│       └── PatternDetectorAdapter.java                  # [擴充] 轉換並傳遞策略覆寫參數
├── presentation/
│   ├── controller/
│   │   ├── DlpPolicyController.java                     # [擴充] /{policyId}/rules 子資源端點
│   │   └── DlpDictionaryKeywordController.java          # [新增] /api/v1/dlp/dictionary-keywords 端點
│   └── exception/GlobalExceptionHandler.java            # [擴充] DictionaryKeyword 404/409 與 PolicyRule 404
└── config/init/
    └── DlpDefaultDictionaryInitializer.java             # [新增] @Order(16) 啟動冪等預載詞典並刷新 Trie
```

---

## 5. 測試與驗收策略（BDD Gherkin）

1. **策略級規則覆寫驗證（`PolicyRuleOverrideUseCaseTests`）**：
   * 同一份含台灣公司統編 `"單據 24536806 確認"` 文本：
     * 預設策略維持 `AUDIT (0.60)`；
     * 建立另一策略並透過 `UpsertPolicyRuleUseCase` 將 `TW_UNIFIED_BUSINESS_NO` 基礎分調高為 `0.55` + 校驗加分 `0.40`（合計 `0.95`）並新增專屬上下文詞 `"專案代號"` → 同一文本立即升級為 `BLOCK (0.95)`，而預設策略不受影響！
   * 透過 `UpsertPolicyRuleUseCase` 將某策略下的 `EMAIL` 覆寫設為 `enabled = false` → 該策略掃描 Email 立即略過放行。
   * 透過 `DeletePolicyRuleUseCase` 刪除覆寫 → 立即恢復沿用全域預設分數。
2. **敏感詞典資料庫化與熱重載驗證（`DictionaryKeywordUseCaseTests`）**：
   * 啟動自動預載 10 個預設詞（`builtIn = true`），且引擎 `keywordCount() == 10`。
   * 動態新增自訂併購專案代號 `"Project-Orion"`（`score = 0.96`）→ 不重啟立即於 `InspectTextUseCase` 觸發 `BLOCK (0.96)`，重複大小寫 `"project-orion"` 拋出 `DuplicateDictionaryKeywordException (409)`。
   * 更新停用或刪除 `"Project-Orion"` → 立即自線上 `Trie` 快照移除，掃描回復 `ALLOW`。
   * 嘗試硬刪除 `builtIn = true` 內建詞（如 `極機密`）→ 拋出 `IllegalArgumentException (400)` 保護內建詞。
3. **REST API 端對端測試（`DlpRestApiTests`）**：
   * 驗證 `/api/v1/dlp/policies/{policyId}/rules`（`PUT / GET / DELETE`）與 `/api/v1/dlp/dictionary-keywords`（`POST / GET / PUT / DELETE`）完整閉環及 OpenAPI `/v3/api-docs` 路徑曝光。

---

## 6. 實作確認定案記錄

1. **策略覆寫 `contextKeywords` 為空陣列 `[]` 時的行為（已定案實作）**：
   * 空陣列代表「僅調校三段分數、沿用全域預設上下文關鍵字」，避免僅想調分數卻意外清空關鍵字；若想關閉上下文加權，將 `contextBoostScore` 設為 `0.0` 即可。
2. **`dlp_policy_rule` 預設示範資料配置（已定案實作）**：
   * 為避免覆寫預設全域規則（含透過 `/api/v1/dlp/pattern-rules` 動態掛載至相同 `SensitivityType` 的跨國規則如 `JP_MY_NUMBER`、`EU_DE_IBAN`），`policy-default-tw` 保持零覆寫以完整繼承全域規則庫；4 筆示範策略覆寫（`rule-ai-strict-*`）改掛載於 `policy-ai-strict` 嚴格策略下供 H2／Swagger 檢視與體驗。
