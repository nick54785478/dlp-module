# L1 敏感詞典掃描模組（Aho-Corasick）運作模式與維護手冊

> **上級文件**：[純文字機敏資料掃描、計分與處置機制說明書](./text-inspection-mechanism-maintenance.md)  
> **模組定位**：L1 確定性快速偵測管線中的**「多關鍵字詞典掃描引擎」**（對應機敏分類 `CUSTOM_KEYWORD`），專責在單次線性掃描內揪出沒有固定格式、但具企業機密意義的特定標記、內部專案代號與敏感黑名單詞彙。

---

## 1. 為什麼需要敏感詞典模組？（與 RE2/J 規則引擎的差異）

在企業實務中，外洩資料並不只有「有固定長度和格式」的結構化資料（如身分證、信用卡、API Key），大量機密文件更常靠**特定業務詞彙**來識別：

| 比較面向 | L1 結構化規則引擎（RE2/J） | L1 敏感詞典引擎（Aho-Corasick） |
| :--- | :--- | :--- |
| **偵測目標** | 固定外觀規則（身分證、統編、卡號、Email、JWT、私鑰） | 無固定格式之企業專屬詞彙（機密等級標記、未公開專案代號、併購代號、核心客戶黑名單） |
| **對應分類** | 12 類結構化 `SensitivityType` | `CUSTOM_KEYWORD` |
| **傳統作法痛點** | 複雜正則可能引發 ReDoS | 若用迴圈逐一 `contains()` 比對 $K$ 個詞，複雜度為 $O(K \times N)$；詞庫上萬筆時延遲爆炸 |
| **本模組演算法** | Google RE2/J 線性自動機 | **Aho-Corasick 多模式自動機**，掃描文本僅需走過一次，時間複雜度恆為 **$O(N + M + Z)$** |

> 其中 $N$ 為待檢文本字數、$M$ 為詞典所有關鍵字總字長（僅啟動編譯一次）、$Z$ 為實際命中筆數。即使載入數千～數萬組專案代號與黑名單詞彙，單次掃描時間仍維持在**毫秒級**且不受詞庫數量大幅拖慢。

---

## 2. Aho-Corasick 核心運作原理

Aho-Corasick 的核心思想是**「啟動期花一次工把所有詞彙編成狀態機，掃描期只從頭到尾讀文本一次、絕不回頭」**，分為兩個階段：

### 2.1 啟動期（Compile-Time）：建立前綴樹（Trie）與失敗指標

系統啟動時，將所有關鍵字編譯成一棵不可變的有限狀態自動機（`Trie`）：
1. **前綴樹（Trie）**：共用相同開頭字元的詞彙會合併成相同分支（例如 `最高機密`、`最高指令` 共用 `最 → 高`）。
2. **失敗指標（Failure Link）**：當某個字元比對失敗時，自動機不會退回文本上一個位置重頭比對，而是沿失敗指標直接跳到「當前已匹配後綴所對應的最長合法前綴節點」，繼續處理下一個字元。
3. **輸出標記（Emit）**：凡是走到某個關鍵字結尾節點，即立即記錄該詞彙的起訖索引。

```mermaid
flowchart LR
    R(("Root")) --> A1["極"] --> A2["機"] --> A3(("密 [0.95]"))
    R --> B1["最"] --> B2["高"] --> B3["機"] --> B4(("密 [0.95]"))
    R --> C1["內"] --> C2["部"] --> C3["機"] --> C4(("密 [0.75]"))
    B3 -. "失敗跳轉 (Failure Link)" .-> A2
```

### 2.2 掃描期（Runtime）：本模組開啟的兩項關鍵規則

本模組建立 `Trie` 時明確啟用以下兩個選項，確保企業中文／英文混排情境下的精準度與防雜訊能力：

| 自動機設定 | 運作行為 | 實際效果範例 |
| :--- | :--- | :--- |
| **`ignoreCase()`** | 英文不分大小寫比對 | 詞庫註冊 `STRICTLY CONFIDENTIAL` 時，文本出現 `strictly confidential` 或 `Strictly Confidential` 皆會命中 |
| **`ignoreOverlaps()`** | **重疊詞彙採「最長優先、互不重疊」** | 詞庫同時註冊 `機密 (0.70)` 與 `最高機密 (0.95)` 時，掃描 `"此為最高機密計畫書"` **只回報 1 筆 `最高機密 (0.95)`**，不會把裡面的子詞 `機密` 再重複告警一次 |

---

## 3. 模組端到端運作流程

敏感詞典模組在整個 DLP 系統中的生命週期分為「啟動裝配」與「請求掃描」兩段：

```mermaid
flowchart TD
    subgraph Startup["啟動預載與免重啟熱重載（P3-12 資料庫化 + AtomicReference）"]
        Y["application.yml (dlp.dictionary.*)"] --> INIT["DlpDefaultDictionaryInitializer (@Order 16)\n冪等預載內建詞至 dlp_dictionary_keyword"]
        API["REST API /api/v1/dlp/dictionary-keywords\n(POST / PUT / DELETE)"] --> DB[("dlp_dictionary_keyword")]
        INIT --> DB
        DB --> REL["DictionaryKeywordReloaderAdapter\n背景重建不可變 Trie + keywordScores"]
        REL -. "snapshotRef.set() 原子切換" .-> E["AhoCorasickDictionaryEngine\nAtomicReference&lt;DictionarySnapshot&gt;"]
        E --> AD["DictionaryDetectorAdapter"]
    end

    subgraph Runtime["請求掃描期（文字掃描 & 檔案掃描共用，零鎖競爭）"]
        REQ["待檢純文字 / Tika 抽出之文件文字"] --> CHK{"當前套用策略 enabledTypes\n是否勾選 CUSTOM_KEYWORD?"}
        CHK -- "否" --> SKIP["零耗損直接略過"]
        CHK -- "是" --> SCAN["snapshotRef.get().trie().parseText(content)"]
        SCAN --> IDX["閉區間轉半開區間\nend = emit.getEnd() + 1"]
        IDX --> SCORE["查表取得該詞信心分數\n(找不到時退回 defaultScore)"]
        SCORE --> MASK["即時去敏證據產出\nCUSTOM_KEYWORD:<部分遮罩>"]
        MASK --> S4["匯入階段四：與 RE2/J 結果一併\n過濾、取最高分、門檻決策與去敏稽核"]
    end

    AD -. "透過 DictionaryDetectorPort 注入" .-> CHK
```

### 3.1 三個關鍵設計細節

1. **策略開關精準控制（Opt-in）**：
   * 只有當套用策略的 `enabledTypes` 包含 **`CUSTOM_KEYWORD`** 時，編排服務才會呼叫 `DictionaryDetectorPort.detect(content)`。
   * 預設的 `policy-default-tw` 聚焦於 12 類結構化個資與憑證，未強制開啟 `CUSTOM_KEYWORD`；各業務線可依需求建立專屬策略並勾選 `CUSTOM_KEYWORD` 啟用。
2. **索引座標對齊（Inclusive → Half-Open）**：
   * `org.ahocorasick` 套件回傳的 `Emit.getEnd()` 是**閉區間**（包含最後一個字元索引）；而本系統所有元件（`TextSpan`、`DataMaskingEngine`）皆統一採用 Java 標準**半開區間 `[startIndex, endIndex)`**。
   * 因此引擎在轉換時會固定執行 `int end = emit.getEnd() + 1`，確保 `content.substring(start, end)` 與自動遮罩位置分毫不差，不會少遮最後一個字。
3. **零明文證據保護（Zero-Plaintext Audit）**：
   * 命中當下引擎即呼叫 `DataMaskingEngine.maskSegment(matchedText, PARTIAL_MASK)` 產出 `maskedSnippet`：
     * 短詞（≤ 4 字，例如 `極機密`、`最高機密`）→ 全星號 `CUSTOM_KEYWORD:***`、`CUSTOM_KEYWORD:****`
     * 中長詞（≥ 8 字，例如 `strictly confidential`）→ 留頭尾各 3 碼 `CUSTOM_KEYWORD:str***************ial`
   * 確保即使機密專案代號本身屬於機敏資訊，也不會以明文留存在回應明細或 H2 稽核表內。

### 3.2 與 RE2/J 結構化規則引擎的協作與匯流規則

Aho-Corasick 敏感詞典引擎與 RE2/J 結構化規則引擎**屬於同一個掃描流程**，在 L1 階段以平行子引擎各自獨立掃描後，將命中清單匯流至階段四統一處置，遵循**「決策擇最高分，明細／遮罩／稽核取聯集全保留」**原則：

| 匯流維度 | 處理原則 | 具體行為 |
| :--- | :--- | :--- |
| **整體風險與最終處置動作** | **擇最高分（`max`）** | 將 RE2/J 與 Aho-Corasick 所有達標命中一併比較，取全場最高分 `highestScore` 決定最終處置（`ALLOW` / `AUDIT` / `MASK` / `DELEGATE_ENCRYPT` / `BLOCK`）。 |
| **命中明細（`findings`）** | **取聯集（全部保留）** | 兩邊只要單筆分數 `>= auditThreshold` 皆完整保留，不會因另一邊分數較高就捨棄較低分的命中。 |
| **去敏遮罩（`MASK`）** | **全數區間一起遮罩** | 兩邊命中的所有文字區間皆一併替換；若兩引擎命中位置重疊，`DataMaskingEngine` 會先合併重疊區間再替換。 |
| **零明文稽核落盤** | **逐筆落盤並標註來源** | 所有達標命中寫入同一筆稽核主檔下之明細表，以 `detector_name` 區分 `pattern-re2j` 與 `dictionary-aho-corasick`。 |

**跨引擎匯流實例**（假設策略門檻 `0.40 / 0.70 / 0.90`，同時啟用結構化規則與 `CUSTOM_KEYWORD`）：
* **情境 A（兩處皆保留並遮罩）**：文本 `"本文件僅供內部使用，聯絡人 A123456789"`
  * Aho-Corasick 命中 `僅供內部使用`（`0.75`）；RE2/J 命中 `A123456789`（`0.80`）。
  * `highestScore = max(0.75, 0.80) = 0.80` → 決策為 **`MASK`** → 兩處區間一次全部遮罩，且稽核明細保留 2 筆。
* **情境 B（由詞典高分主導阻斷）**：文本 `"單據 24536806 屬極機密資料"`
  * RE2/J 命中無上下文統編 `24536806`（`0.60`，單獨僅為 `AUDIT`）；Aho-Corasick 命中 `極機密`（`0.95`）。
  * `highestScore = max(0.60, 0.95) = 0.95` → 決策升級為 **`BLOCK`**（`processedContent = null`），且稽核明細同樣完整記錄統編與極機密共 2 筆證據。

---

## 4. 系統預設詞庫與處置落點

系統開箱即內建兩級企業機密詞庫，在標準門檻（`audit=0.40` / `mask=0.70` / `block=0.90`）下的實際處置如下：

| 風險分級 | 預設分數 | 系統內建詞彙 | 標準門檻下處置 | 設計意圖 |
| :--- | :---: | :--- | :---: | :--- |
| **一般敏感詞（`keywords`）** | `0.75` | `僅供內部使用`、`內部機密`、`公司機密`、`INTERNAL USE ONLY`、`CONFIDENTIAL` | **`MASK`**（遮罩放行＋稽核） | 常見內部文件頁首／浮水印，先遮罩並留存稽核軌跡，避免過度阻斷正常作業 |
| **極機密加權詞（`weightedKeywords`）** | `0.95` | `極機密`、`最高機密`、`絕密`、`STRICTLY CONFIDENTIAL`、`TOP SECRET` | **`BLOCK`**（直接阻斷＋稽核） | 最高等級機密標記，一經檢出直接阻斷外流（`processedContent = null`） |

> **重複詞彙處理原則**：若同一詞彙同時出現在 `keywords` 與 `weightedKeywords`（或大小寫不同），編譯期統一轉小寫並以 **`Math.max`** 保留較高風險分數，防止設定疏失導致高風險詞被降權。

---

## 5. 外部化配置、資料庫管理 API 與維運調校指南

自 **P3-12** 起，敏感詞典支援**雙軌維護**（啟動預載 `application.yml` ＋ 執行期 REST API 零停機熱重載）：

1. **執行期免重啟管理（推薦）**：透過 `/api/v1/dlp/dictionary-keywords` 執行 `POST`（新增專案代號／黑名單）、`PUT`（調分或停用，含內建詞）、`GET`（查詢／檢索）與 `DELETE`（刪除自訂詞；內建詞 `builtIn=true` 禁止硬刪除），每次寫入皆持久化至 `dlp_dictionary_keyword` 並背景重建 `Trie` 透過 `AtomicReference` 無鎖原子切換。
2. **啟動期預設種子（`application.yml`）**：應用啟動時由 `DlpDefaultDictionaryInitializer`（`@Order(16)`）讀取 `dlp.dictionary.*` 並依 `normalized_keyword` 冪等寫入資料庫（不覆蓋已存在資料），**無需修改 Java 程式碼**：

```yaml
dlp:
  dictionary:
    enabled: true              # 設為 false 可全域關閉詞典掃描（立即回傳空清單）
    default-score: 0.75        # 一般 keywords 命中的預設信心分數
    keywords:
      - 僅供內部使用
      - 內部機密
      - Project-Apollo         # 新增企業內部專案代號（預設 0.75）
    weighted-keywords:
      極機密: 0.95
      最高機密: 0.95
      Project-Titan-M&A: 0.98  # 新增極高風險併購專案代號（直接觸發阻斷）
```

### 詞庫維運檢核清單
- [ ] **避免註冊過短的泛用詞**：例如避免直接註冊 `"內部"`、`"機密"`、`"秘密"` 等 2 字泛用詞（容易在 `"內部會議"`、`"商業秘密法"` 造成誤報）；應優先註冊完整標記語（如 `"僅供內部使用"`、`"公司機密"`、`"極機密"`）。
- [ ] **確認策略已勾選 `CUSTOM_KEYWORD`**：詞庫設定完成後，目標業務線所套用的策略必須於 `enabledTypes` 包含 `CUSTOM_KEYWORD`，否則該策略下的掃描不會觸發詞典比對。
- [ ] **與檔案掃描自動聯動**：由於 `InspectDocumentCommandService` 複用同一套偵測管線，設定於詞庫中的關鍵字也會自動生效於 PDF、Office、純文字與 ZIP 壓縮檔內的文字掃描。

---

## 6. 對應程式碼實作

### 6.1 原始碼位置對照

| 職責 | 原始碼檔案 | 說明 |
| :--- | :--- | :--- |
| 外部化詞典屬性配置（`dlp.dictionary.*`） | [DlpDictionaryProperties.java](../../src/main/java/com/dlp/config/properties/DlpDictionaryProperties.java) | 啟動期預設詞庫與總開關屬性綁定 |
| 啟動冪等預載與自動機初始化 | [DlpDefaultDictionaryInitializer.java](../../src/main/java/com/dlp/config/init/DlpDefaultDictionaryInitializer.java) ｜ [DlpEngineConfig.java](../../src/main/java/com/dlp/config/config/DlpEngineConfig.java) | `@Order(16)` 冪等寫入 10 個內建詞並刷新線上快照 |
| 敏感詞典持久化實體與儲存庫 | [DictionaryKeywordEntity.java](../../src/main/java/com/dlp/infrastructure/persistence/dictionary/entity/DictionaryKeywordEntity.java) ｜ [DictionaryKeywordJpaRepository.java](../../src/main/java/com/dlp/infrastructure/persistence/dictionary/repository/DictionaryKeywordJpaRepository.java) | 充血模型對應 `dlp_dictionary_keyword`（不分大小寫唯一鍵） |
| 敏感詞典管理 API 與 CQRS 服務 | [DlpDictionaryKeywordController.java](../../src/main/java/com/dlp/presentation/controller/DlpDictionaryKeywordController.java) ｜ [DictionaryKeywordCommandService.java](../../src/main/java/com/dlp/application/service/DictionaryKeywordCommandService.java) | `/api/v1/dlp/dictionary-keywords` 完整 CRUD 與寫入即熱重載 |
| Aho-Corasick 自動機與無鎖熱重載引擎 | [AhoCorasickDictionaryEngine.java](../../src/main/java/com/dlp/infrastructure/engine/detection/dictionary/AhoCorasickDictionaryEngine.java) | `AtomicReference<DictionarySnapshot>` 支援 `reload()` 原子熱切換 |
| 適配層協調遮罩引擎與熱重載 | [DictionaryDetectorAdapter.java](../../src/main/java/com/dlp/infrastructure/adapter/DictionaryDetectorAdapter.java) ｜ [DictionaryKeywordReloaderAdapter.java](../../src/main/java/com/dlp/infrastructure/adapter/DictionaryKeywordReloaderAdapter.java) | 統一組裝零明文證據與觸發背景重建自動機 |
| 掃描管線中依 `CUSTOM_KEYWORD` 開關觸發 | [InspectTextCommandService.java](../../src/main/java/com/dlp/application/service/InspectTextCommandService.java) | 策略勾選 `CUSTOM_KEYWORD` 時併入 L1 掃描匯流 |
| 引擎單元與資料庫熱重載整合測試 | [AhoCorasickDictionaryEngineTests.java](../../src/test/java/com/dlp/infrastructure/engine/detection/dictionary/AhoCorasickDictionaryEngineTests.java) ｜ [DictionaryKeywordUseCaseTests.java](../../src/test/java/com/dlp/application/service/DictionaryKeywordUseCaseTests.java) | 驗證中英文、最長重疊匹配、熱重載與內建詞刪除保護 |

### 6.2 核心引擎與適配層解耦實作片段

```java
// AhoCorasickDictionaryEngine.java — 專司詞典偵測，不依賴 DataMaskingEngine，輸出純 DetectionMatch
public List<DetectionMatch> scan(String content) {
    if (!enabled || trie == null || content == null || content.isEmpty()) {
        return List.of();
    }
    Collection<Emit> emits = trie.parseText(content);
    if (emits.isEmpty()) {
        return List.of();
    }

    List<DetectionMatch> matches = new ArrayList<>(emits.size());
    for (Emit emit : emits) {
        int start = emit.getStart();
        // Aho-Corasick Emit.getEnd() 為閉區間（inclusive），須 +1 轉為系統統一之半開區間 [start, end)
        int end = emit.getEnd() + 1;
        if (start < 0 || end > content.length() || end <= start) {
            continue;
        }
        double score = keywordScores.getOrDefault(emit.getKeyword().toLowerCase(Locale.ROOT), defaultScore);
        matches.add(new DetectionMatch(
                SensitivityType.CUSTOM_KEYWORD,
                new TextSpan(start, end),
                new ConfidenceScore(score),
                DETECTOR_NAME
        ));
    }
    return matches;
}

// DictionaryDetectorAdapter.java — 適配層統一協調 DataMaskingEngine 組裝零明文證據
@Override
public List<DetectionFindingGottenResult> detect(String content) {
    List<DetectionMatch> matches = dictionaryEngine.scan(content);
    return DetectionFindingAssembler.toFindings(content, matches, dataMaskingEngine);
}
```
