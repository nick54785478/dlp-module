# L1 企業精準名單比對模組（EDM）運作模式與維護手冊

> **上級文件**：[純文字機敏資料掃描、計分與處置機制說明書](./text-inspection-mechanism-maintenance.md)  
> **關聯文件**：[L1 企業精準名單比對設計書（P2-9）](../02-architecture/exact-data-match-design.md) ｜ [EDM 精準名單測試與驗收指南](../04-testing/edm-testing-guide.md)  
> **模組定位**：L1 確定性快速偵測管線中的**「零明文企業精準名單比對引擎（Exact Data Match）」**（對應機敏分類 `EXACT_DATA_MATCH`、`detectorName = "edm-bloom-filter"`），專責在不儲存客戶／員工原始明文的前提下，於亞毫秒內精準辨識企業核心名單（VIP 客戶身分證、高管信箱、專屬客編、核心卡號等）是否外流。

---

## 1. 為什麼需要 EDM 精準名單模組？（L1 三大引擎職責對照）

在企業實務中，單靠「格式規則」或「敏感詞彙」仍無法回答「**這筆資料究竟是誰的**」——例如一般會員身分證可能只需遮罩放行，但**董事長或高資產 VIP 客戶的身分證／專屬客編**一旦出現就必須立刻阻斷。EDM 補足了 L1 偵測管線的最後一塊拼圖：

| 比較面向 | L1 結構化規則引擎（RE2/J） | L1 敏感詞典引擎（Aho-Corasick） | L1 企業精準名單引擎（Guava EDM） |
| :--- | :--- | :--- | :--- |
| **偵測目標** | 固定外觀與檢核碼規則（台灣身分證、統編、卡號、Email、API Key 等 12 類） | 無固定格式之機密標記與專案代號（`極機密`、`Project-Apollo`） | **企業特定實體名單**（VIP 身分證、高管信箱、專屬 VIP 客編、機密員工編號） |
| **對應機敏分類** | 12 類結構化 `SensitivityType` | `CUSTOM_KEYWORD` | `EXACT_DATA_MATCH` |
| **底層資料結構** | Google RE2/J 線性自動機 + 演算法校驗 | Aho-Corasick Trie 有限狀態自動機 | **Guava `BloomFilter` + 選配 `Set<String>` 精準確認** |
| **掃描複雜度** | $O(N)$ 線性時間 | $O(N + M + Z)$ 單趟掃描 | **$O(T)$**（$T$ 為切出之候選 Token 數，單次查詢百奈秒級） |
| **記憶體安全特性** | 規則僅存樣式（無個資） | 記憶體保留關鍵字 Trie | **零明文儲存**：僅存 Salted SHA-256 單向不可逆指紋 |
| **預設信心分數** | 依三段計分動態計算（`0.55` ～ `1.00`） | 一般詞 `0.75` / 加權詞 `0.95` | 預設 **`0.95`**（標準策略下直接觸發 **`BLOCK`**） |

---

## 2. EDM 核心運作原理（零明文、防繞過、雙階段查詢）

EDM 模組由三個職責清晰分離的純 Java 元件組成：**正規化與加鹽指紋（`EdmTokenNormalizer`）**、**智慧分詞器（`EdmTokenizer`）**、**雙階段查詢與無鎖快照引擎（`BloomFilterEdmEngine`）**。

### 2.1 統一正規化與加鹽指紋（`EdmTokenNormalizer`）

為防範攻擊者透過全形字、改小寫或插入連字號／空白來繞過精準比對，**「索引建置（或來源端離線預先雜湊）」與「執行期掃描比對」必須執行完全一致的正規化流程**：

1. **去首尾空白與 Unicode NFKC 正規化**：將全形英數（如 `Ａ１２３４５６７８９`）統一轉為半形（`A123456789`）。
2. **固定語系小寫化（`Locale.ROOT`）**：避免大小寫差異與特殊語系字元轉換歧義。
3. **選配移除分隔符（`stripSeparators = true`）**：去除所有連字號（`-`）與空白字元，使 `4532-0151-1283-0366`、`4532 0151 1283 0366` 與 `4532015112830366` 收斂至同一正規化字串。
4. **企業專屬加鹽單向雜湊**：計算 `SHA-256(salt + ":" + normalized)`，輸出 64 碼小寫十六進位字串。

| 原始輸入寫法 | 正規化結果（`stripSeparators=true`） | 加鹽雜湊輸入（範例 `salt = corp-salt`） | 說明 |
| :--- | :--- | :--- | :--- |
| `A123456789` | `a123456789` | `corp-salt:a123456789` | 標準半形大寫 |
| `Ａ１２３４５６７８９` | `a123456789` | `corp-salt:a123456789` | 全形英數繞過 → **完全對齊同一指紋** |
| `VIP-2026-88991` | `vip202688991` | `corp-salt:vip202688991` | 企業自訂客編去連字號 |
| `4532 0151 1283 0366` | `4532015112830366` | `corp-salt:4532015112830366` | 空白分隔卡號去空白 |
| `Vip.CEO@Corp.TW` | `vip.ceo@corp.tw` | `corp-salt:vip.ceo@corp.tw` | Email 保留 `.` 與 `@` 並轉小寫 |

> **為什麼必須加鹽（Salted SHA-256）？**  
> 台灣身分證字號、手機號碼等資料的可能組合空間極小（僅數千萬至上億種）；若採用未加鹽的裸 SHA-256，一旦指紋檔外洩，攻擊者可在數分鐘內以彩虹表暴力反查出完整明文名單。強制加上企業機密鹽值（`DLP_EDM_SALT`）即可徹底阻絕離線彩虹表反推。

---

### 2.2 三類智慧分詞與原文區間對齊（`EdmTokenizer`）

`EdmTokenizer` 負責從待掃描文本中切出所有候選詞彙，並精準保留每個詞彙在**原始文本**中的半開字元區間 `[startIndex, endIndex)`，確保後續 `DataMaskingEngine` 遮罩替換位置分毫不差：

| 分詞策略 | 觸發條件 | 處理規則與支援情境 |
| :--- | :--- | :--- |
| **1. 英數與識別碼分詞** | 永遠執行 | 支援半形／全形英數為起訖點，內部允許 `-`、`_`、`.`、`@`、`+`；天然支援中英緊鄰無空白（如 `"客編VIP-2026-88991已核發"`），並自動裁剪句尾誤納入之句點／連字號（如 `"vip.ceo@corp.tw."` → `"vip.ceo@corp.tw"`）。正規化後長度須 `>= minTokenLength` 才送查。 |
| **2. 空白分隔數字組** | `stripSeparators = true` | 以正則 `\d{3,4}(?: \d{3,4}){2,3}` 額外辨識以單一空白分隔之 3～4 段數字組（如 `4532 0151 1283 0366`、`0912 345 678`），避免空白拆散卡號或手機號導致漏報。 |
| **3. 中文連續漢字滑動視窗（CJK N-gram）** | `enableCjkNgram = true`（預設關閉） | 針對連續 Unicode `HAN` 漢字區段，滑動產生長度介於 `cjkMinLen ~ cjkMaxLen`（預設 2～4 字）之候選詞，用於純中文 VIP 姓名精準比對（如 `"拜訪貴賓陳大文先生"` 切出 `"陳大文"`）。 |

---

### 2.3 雙階段查詢與無鎖原子熱重載（`BloomFilterEdmEngine`）

引擎內部以 `AtomicReference<EdmSnapshot>` 持有不可變查詢快照，執行期讀取**完全無鎖（Lock-Free）**，並支援在不停機狀態下呼叫 `reload(prehashedFingerprints, rawSeedValues)` 原子切換整份名單快照：

```mermaid
flowchart LR
    T["候選 Token\n(EdmTokenizer)"] --> N["正規化 + Salted SHA-256\n(EdmTokenNormalizer)"]
    N --> S1{"第一道：Guava BloomFilter\nmightContain(hash)?"}
    S1 -- "false (99.9%+ 無關詞)" --> OUT1["立即淘汰（零假陰性）"]
    S1 -- "true (極少數候選)" --> MODE{"exactConfirmationEnabled?"}
    MODE -- "false (純 BloomFilter 模式)" --> HIT["判定命中\n(受 fpp 機率上限約束)"]
    MODE -- "true (預設雙階段模式)" --> S2{"第二道：exactHashes.contains(hash)?"}
    S2 -- "false (濾除 Bloom 誤判)" --> OUT2["安全排除"]
    S2 -- "true" --> HIT0["確認命中\n(0% 假陽性)"]
```

#### 雙模式記憶體與精準度權衡（供維運容量規劃參考）

| 名單規模 | 雙階段模式（`exact-confirmation-enabled=true`，預設） | 純 BloomFilter 模式（`exact-confirmation-enabled=false`） | 適用情境建議 |
| :---: | :--- | :--- | :--- |
| **10 萬筆** | BloomFilter ~180 KB + `Set<String>` ~12 MB ≈ **~12 MB**（**0% 假陽性**） | BloomFilter（`fpp=0.001`）≈ **~180 KB**（0.1% 假陽性） | **強烈建議預設雙階段**，記憶體極小且零誤報 |
| **100 萬筆** | BloomFilter ~1.8 MB + `Set<String>` ~120 MB ≈ **~122 MB**（**0% 假陽性**） | BloomFilter（`fpp=0.0001`）≈ **~2.4 MB**（0.01% 假陽性） | Heap 充裕採雙階段；資源受限可切換純 Bloom + 低 `fpp` |
| **1,000 萬筆** | `Set<String>` 約 ~1.2 GB（需加大 JVM Heap 或改用外置 Redis/RocksDB） | BloomFilter（`fpp=0.0001`）≈ **~24 MB**（0.01% 假陽性） | 建議關閉本機 `exactHashes`，或改以外部快取／分散式索引實作 `ExactDataMatcherPort` |

---

### 2.4 重疊區間最長優先過濾

當同一字元區段同時被多個候選詞命中時（例如同時開啟 `stripSeparators` 導致整組卡號與其中一段數字同時命中，或 CJK N-gram 命中重疊子詞），`selectNonOverlappingMatches()` 會依**「起點升冪、終點降冪（最長優先）」**排序，並跳過所有 `startIndex < lastEnd` 的重疊子區間，確保每個外洩區段僅回報 1 筆最完整的 `EXACT_DATA_MATCH` 命中。

---

## 3. 模組端到端運作流程與跨引擎匯流

EDM 模組在整體 DLP 系統中的裝配、請求掃描與跨引擎匯流流程如下：

```mermaid
flowchart TD
    subgraph Startup["啟動期（組裝不可變指紋快照，記憶體零明文）"]
        ENV["application.yml + 環境變數\n(DLP_EDM_SALT / PREHASHED / SEED)"] --> PROP["DlpEdmProperties\n(com.dlp.config.properties)"]
        PROP --> CFG["DlpEngineConfig\n建置並驗證 EdmIndexSpec"]
        CFG --> ENG["BloomFilterEdmEngine\n建構不可變 EdmSnapshot\n(BloomFilter + 選配 exactHashes)"]
        ENG --> ADP["ExactDataMatcherAdapter\n自動覆蓋 DlpOptionalPortConfig No-op Bean"]
    end

    subgraph Runtime["請求掃描期（文字掃描 & 檔案掃描共用）"]
        REQ["待檢純文字 / Tika 抽出文件文字"] --> CHK{"策略 enabledTypes\n包含 EXACT_DATA_MATCH?"}
        CHK -- "否" --> SKIP["零耗損直接略過"]
        CHK -- "是" --> SCAN["BloomFilterEdmEngine.scan()\n輸出純 DetectionMatch"]
        SCAN --> ASM["ExactDataMatcherAdapter\n呼叫 DetectionFindingAssembler\n以 DataMaskingEngine 產出零明文證據"]
        ASM --> MERGE["匯入階段四：與 RE2/J、Aho-Corasick 結果一併\n過濾、取最高分、L2 短路、處置與去敏稽核"]
    end

    ADP -. "透過 ExactDataMatcherPort 注入" .-> CHK
```

### 3.1 三個關鍵架構設計細節

1. **策略開關精準隔離（Opt-in）**：
   * 只有當本次套用策略的 `enabledTypes` 包含 **`EXACT_DATA_MATCH`** 時，`InspectionCommandService.runLayeredDetection()` 才會呼叫 `ExactDataMatcherPort.detect(content)`。
   * 預設策略 `policy-default-tw` 未強制開啟 `EXACT_DATA_MATCH`，且預載名單預設為空清單，確保開箱即用零誤報。
2. **純偵測解耦（方案 A 架構原則）**：
   * `infrastructure/engine/detection/edm/` 內的所有類別**零依賴 `DataMaskingEngine` 與 Spring 框架**；引擎僅回傳純粹的 `DetectionMatch`（含分類、原文半開區間、信心分數與 `edm-bloom-filter` 標記）。
   * 零明文證據（如 `EXACT_DATA_MATCH:A12****789`）統一由 `ExactDataMatcherAdapter` 透過 `DetectionFindingAssembler` 協調 `DataMaskingEngine` 組裝。
3. **L2 效能短路保護**：
   * EDM 預設命中分數為 `0.95`，在標準策略（`blockThreshold = 0.90`）下將直接達標阻斷，使管線**立即短路跳過耗時的 L2 本地 AI（NER / 語意覆核）**，大幅降低高風險外洩攔截延遲。

### 3.2 與 RE2/J、Aho-Corasick 的跨引擎匯流原則

EDM 與 RE2/J、Aho-Corasick 同屬 L1 平行子引擎，結果匯流至階段四一律遵循**「決策擇最高分，明細／遮罩／稽核取聯集全保留」**：

* **經典升級場景（無上下文身分證命中 VIP 名單）**：
  * 待檢文本 `"人員編號 A123456789 已核發"`，策略同時啟用 `TW_NATIONAL_ID` 與 `EXACT_DATA_MATCH`（門檻 `0.40 / 0.70 / 0.90`）。
  * `pattern-re2j` 判定無上下文台灣身分證 → **`0.80`**（原本僅 `MASK`）；
  * `edm-bloom-filter` 比對命中企業 VIP 名單 → **`0.95`**；
  * 彙整後 `highestScore = max(0.80, 0.95) = 0.95` → **直接升級為 `BLOCK`（`processedContent = null`）**，且稽核明細表完整保留 `pattern-re2j` 與 `edm-bloom-filter` 共 **2 筆**零明文證據，便於資安團隊同時追查「資料類型」與「命中 VIP 名單」雙重原因。
* **與檔案掃描自動聯動**：
  * `InspectionCommandService` 統一編排純文字與檔案之 L1 偵測管線，故上傳 PDF、Office、CSV、HTML 與 ZIP 壓縮檔內含的文字皆自動受 EDM 保護。

---

## 4. 外部化配置與環境變數維護參考

所有 EDM 參數皆集中管理於 [application.yml](../../src/main/resources/application.yml) 並綁定環境變數（`DLP_EDM_*`），`DlpEdmProperties` 類別本身不硬編碼敏感鹽值或環境預設值；參數合法性由不可變記錄 [EdmIndexSpec.java](../../src/main/java/com/dlp/infrastructure/engine/detection/edm/model/EdmIndexSpec.java) 於啟動期強制把關（不合法時直接 Fail-Fast 中止啟動）。

### 4.1 完整參數與環境變數對照表

| `application.yml` 屬性鍵 (`dlp.edm.*`) | 對應環境變數 | 預設值 | 啟動期驗證規則（`EdmIndexSpec`） | 維運調校說明 |
| :--- | :--- | :---: | :--- | :--- |
| `enabled` | `DLP_EDM_ENABLED` | `true` | `boolean` | 設為 `false` 可緊急全域關閉 EDM（`scan()` 立即回傳空清單） |
| `salt` | `DLP_EDM_SALT` | `dev-local-edm-salt-change-in-prod` | **`enabled=true` 時不可空白** | 企業專屬雜湊鹽值；**正式環境務必由 Secret Manager / 環境變數覆寫** |
| `expected-insertions` | `DLP_EDM_EXPECTED_INSERTIONS` | `100000` | `> 0` | 預估名單筆數（若實際載入筆數超過此值，系統會自動取 `max(expectedInsertions, actualSize)` 防退化） |
| `fpp` | `DLP_EDM_FPP` | `0.001` | `0.0 < fpp < 1.0` | BloomFilter 目標假陽性率（`0.001` = 0.1%）；關閉 `exact-confirmation` 時建議調降至 `0.0001` |
| `exact-confirmation-enabled` | `DLP_EDM_EXACT_CONFIRMATION_ENABLED` | `true` | `boolean` | `true` 啟用第二道精準集合確認（0% 假陽性）；百萬筆以上超大名單可依 Heap 評估設為 `false` |
| `match-score` | `DLP_EDM_MATCH_SCORE` | `0.95` | `0.0 <= matchScore <= 1.0` | 命中精準名單時賦予之信心分數（預設 `0.95` 直接觸發標準策略 `BLOCK`；觀察期可調降至 `0.60` 改採 `AUDIT`） |
| `min-token-length` | `DLP_EDM_MIN_TOKEN_LENGTH` | `6` | `>= 1` | 正規化後之最小字元長度，過濾高頻無意義短碼（如 `a1`, `id`, `2026`）減少雜湊計算耗損 |
| `strip-separators` | `DLP_EDM_STRIP_SEPARATORS` | `true` | `boolean` | 是否去除 `-` 與空白；**來源端離線雜湊必須與此設定保持一致** |
| `enable-cjk-ngram` | `DLP_EDM_ENABLE_CJK_NGRAM` | `false` | `boolean` | 是否啟用中文連續漢字滑動視窗分詞；僅在名單包含「純中文 VIP 姓名」時開啟 |
| `cjk-min-len` | `DLP_EDM_CJK_MIN_LEN` | `2` | `>= 2` | 中文滑動視窗最小字數 |
| `cjk-max-len` | `DLP_EDM_CJK_MAX_LEN` | `4` | `>= cjkMinLen` | 中文滑動視窗最大字數（覆蓋常見 2～4 字中文姓名，不建議設過大以免暴增候選數） |
| `prehashed-fingerprints` | `DLP_EDM_PREHASHED_FINGERPRINTS` | 預設 1 筆本機測試指紋（對應 `VIP-PREHASH-0001`） | **每筆須為 64 碼十六進位字串** | **正式環境推薦**：來源端預先以 `SHA-256(salt + ":" + normalized)` 算妥之指紋清單（逗號分隔）；更換正式 `DLP_EDM_SALT` 時須同步覆寫 |
| `seed-values` | `DLP_EDM_SEED_VALUES` | 預設 4 筆本機驗收條目（`A123456789`, `vip.ceo@corp.tw`, `VIP-2026-88991`, `4532015112830366`） | 任意非空白字串 | 開發／測試用條目（啟動當下即刻雜湊後丟棄明文）；**正式環境務必設為空字串**並改用 `prehashed-fingerprints` |

### 4.2 正式環境零明文前處理範例

正式環境建議由內網 CRM / HR 資料源端在離線排程內先計算好 Salted SHA-256 指紋，只將指紋檔或環境變數交付給 DLP 節點，確保 DLP 節點連啟動期都不接觸原始明文：

```bash
# Linux / macOS 離線計算單筆指紋（範例：VIP-2026-88991 → 正規化為 vip202688991）
printf '%s' "${DLP_EDM_SALT}:vip202688991" | sha256sum | awk '{print $1}'
```

```powershell
# Windows PowerShell 離線計算單筆指紋
$normalized = "vip202688991"
$sha = [System.Security.Cryptography.SHA256]::Create()
$bytes = [System.Text.Encoding]::UTF8.GetBytes("${env:DLP_EDM_SALT}:${normalized}")
-join ($sha.ComputeHash($bytes) | ForEach-Object { $_.ToString("x2") })
```

---

## 5. 日常維運 SOP、鹽值輪替與故障排除

### 5.1 名單更新與熱重載注意事項
* **執行期熱更新**：若上游系統透過內部管理排程或後續治理 API 呼叫 `BloomFilterEdmEngine.reload(prehashedFingerprints, rawSeedValues)`，引擎會先在背景建立全新不可變 `EdmSnapshot`，建立完成後以 `AtomicReference.set(...)` 原子切換。
* **記憶體峰值預留**：`reload()` 執行瞬間，新舊兩份 `EdmSnapshot` 會短暫並存於 JVM Heap，直到舊快照被 GC 回收；因此若名單達數十萬～百萬筆且啟用 `exactConfirmationEnabled=true`，JVM Heap 應至少預留**名單快照大小的 2.5 倍**安全空間。

### 5.2 鹽值（`DLP_EDM_SALT`）安全與輪替 SOP
1. **禁止使用預設開發鹽值**：正式環境部署檢查清單必須驗證 `DLP_EDM_SALT` 已覆寫為至少 32 字元高熵隨機字串，且由 KMS / Vault / Kubernetes Secret 注入。
2. **鹽值輪替必須同步重算指紋**：變更 `DLP_EDM_SALT` 會導致所有歷史 `prehashedFingerprints` 全面失配。正確輪替順序為：
   1. 來源端以新鹽值重新匯出全量 `prehashedFingerprints`；
   2. 同步更新 DLP 節點之 `DLP_EDM_SALT` 與新指紋集合並完成滾動重啟（或觸發原子重載）；
   3. 抽測已知測試指紋確認命中回傳 `EXACT_DATA_MATCH`（`0.95`）。

### 5.3 常見異常與誤報／漏報排查矩陣

| 異常現象 | 可能根因 | 排查與修復方式 |
| :--- | :--- | :--- |
| **服務啟動失敗並拋出 `IllegalArgumentException`** | 1. `enabled=true` 但 `DLP_EDM_SALT` 為空<br>2. `prehashed-fingerprints` 含有非 64 碼或非十六進位字元<br>3. `fpp`、`match-score`、`cjk-min-len/max-len` 超出合法區間 | 檢查啟動 Log 中 `EdmIndexSpec` 或 `EdmTokenNormalizer.normalizePrehashedFingerprint` 的例外訊息，修正對應環境變數格式。 |
| **名單已載入但掃描完全沒命中（漏報）** | 1. 套用策略的 `enabledTypes` 未勾選 `EXACT_DATA_MATCH`<br>2. `DLP_EDM_ENABLED=false` 或 `indexedRecordCount() == 0`<br>3. 來源端預先雜湊使用的 `salt` 或 `stripSeparators` 與引擎不一致<br>4. 目標詞彙正規化後長度小於 `min-token-length`（預設 6）<br>5. 目標為純中文 VIP 姓名但未開啟 `DLP_EDM_ENABLE_CJK_NGRAM=true` | 依序確認策略 `GET /api/v1/dlp/policies/{id}` → 核對 `EdmTokenNormalizer` 離線正規化結果是否與線上完全一致 → 確認 `min-token-length` 與 `enable-cjk-ngram` 設定。 |
| **中文文本掃描延遲上升或出現假命中** | 開啟 `enable-cjk-ngram=true` 且 `cjk-max-len` 設過大，或關閉了 `exact-confirmation-enabled` | 將 `cjk-min-len` 維持 `2`、`cjk-max-len` 限制於 `3`～`4`，並確保 `exact-confirmation-enabled=true` 杜絕 BloomFilter 假陽性。 |
| **高風險 VIP 僅需先觀察、不要直接阻斷** | 預設 `match-score=0.95` 超過標準 `blockThreshold=0.90` | 導入觀察期可暫時設定 `DLP_EDM_MATCH_SCORE=0.60`（落於 `AUDIT` 區間）或建立獨立策略提高 `blockThreshold`，待確認零誤報後再恢復 `0.95`。 |
| **需要稽核確認 EDM 命中且無明文洩漏** | 驗證 `DLP_INSPECTION_FINDING` 落盤結果 | 查詢 `DETECTOR_NAME = 'edm-bloom-filter'` 之明細紀錄，確認 `SENSITIVITY_TYPE = 'EXACT_DATA_MATCH'` 且 `MASKED_SNIPPET` 皆已遮罩。 |

---

## 6. 對應程式碼實作

### 6.1 原始碼位置對照

| 職責 | 原始碼檔案 | 行號範圍 |
| :--- | :--- | :---: |
| 外部化屬性配置與環境變數綁定（`dlp.edm.*`） | [application.yml](../../src/main/resources/application.yml) ｜ [DlpEdmProperties.java](../../src/main/java/com/dlp/config/properties/DlpEdmProperties.java) | `L98-L125` / `L14-L187` |
| 啟動期組裝不可變設定並註冊引擎 Bean | [DlpEngineConfig.java](../../src/main/java/com/dlp/config/config/DlpEngineConfig.java) | `L81-L107` |
| 引擎不可變設定與啟動期 Fail-Fast 參數驗證 | [EdmIndexSpec.java](../../src/main/java/com/dlp/infrastructure/engine/detection/edm/model/EdmIndexSpec.java) | `L22-L62` |
| 不可變雙階段指紋快照與分詞候選區間載體 | [EdmSnapshot.java](../../src/main/java/com/dlp/infrastructure/engine/detection/edm/model/EdmSnapshot.java) ｜ [TokenCandidate.java](../../src/main/java/com/dlp/infrastructure/engine/detection/edm/model/TokenCandidate.java) | `L17-L46` / `L13-L14` |
| 統一正規化（NFKC / 小寫 / 去分隔符）與 Salted SHA-256 | [EdmTokenNormalizer.java](../../src/main/java/com/dlp/infrastructure/engine/detection/edm/support/EdmTokenNormalizer.java) | `L18-L115` |
| 三類智慧分詞器（英數識別碼、空白數字組、CJK N-gram） | [EdmTokenizer.java](../../src/main/java/com/dlp/infrastructure/engine/detection/edm/support/EdmTokenizer.java) | `L25-L242` |
| Guava BloomFilter 雙階段查詢與無鎖原子熱重載引擎 | [BloomFilterEdmEngine.java](../../src/main/java/com/dlp/infrastructure/engine/detection/edm/BloomFilterEdmEngine.java) | `L37-L232` |
| 出站適配器協調 `DataMaskingEngine` 組裝零明文證據 | [ExactDataMatcherAdapter.java](../../src/main/java/com/dlp/infrastructure/adapter/ExactDataMatcherAdapter.java) ｜ [DetectionFindingAssembler.java](../../src/main/java/com/dlp/infrastructure/adapter/DetectionFindingAssembler.java) | `L19-L50` |
| 掃描管線依 `EXACT_DATA_MATCH` 開關觸發 EDM 偵測 | [InspectionCommandService.java](../../src/main/java/com/dlp/application/service/InspectionCommandService.java) | `L318-L320` |
| EDM 核心引擎單元測試（5 項 BDD 情境） | [BloomFilterEdmEngineTests.java](../../src/test/java/com/dlp/infrastructure/engine/detection/edm/BloomFilterEdmEngineTests.java) | `L1-L159` |

### 6.2 核心引擎查詢與適配層解耦實作片段

```java
// BloomFilterEdmEngine.java — 無鎖快照讀取、雙階段防假陽性查詢與純 DetectionMatch 輸出
public List<DetectionMatch> scan(String content) {
    EdmSnapshot snapshot = snapshotRef.get();
    if (!config.enabled() || snapshot.recordCount() == 0 || content == null || content.isEmpty()) {
        return List.of();
    }

    List<TokenCandidate> candidates = EdmTokenizer.tokenize(content, config);
    if (candidates.isEmpty()) {
        return List.of();
    }

    List<TokenCandidate> matchedCandidates = new ArrayList<>();
    for (TokenCandidate candidate : candidates) {
        String hash = EdmTokenNormalizer.fingerprintRaw(
                candidate.rawText(),
                config.salt(),
                config.stripSeparators()
        );
        if (!hash.isEmpty() && snapshot.containsFingerprint(hash)) {
            matchedCandidates.add(candidate);
        }
    }
    if (matchedCandidates.isEmpty()) {
        return List.of();
    }
    return selectNonOverlappingMatches(matchedCandidates);
}

// EdmSnapshot.containsFingerprint — 第一道 BloomFilter 極速過濾 + 第二道選配 Exact Set 0% 假陽性確認
private boolean containsFingerprint(String fingerprint) {
    if (!bloomFilter.mightContain(fingerprint)) {
        return false;
    }
    return exactHashes == null || exactHashes.contains(fingerprint);
}

// ExactDataMatcherAdapter.java — 適配層統一協調 DataMaskingEngine 組裝零明文證據（方案 A 解耦）
@Override
public List<DetectionFindingGottenResult> detect(String content) {
    List<DetectionMatch> matches = edmEngine.scan(content);
    return DetectionFindingAssembler.toFindings(content, matches, dataMaskingEngine);
}
```
