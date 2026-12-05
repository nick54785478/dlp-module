# L1 企業精準名單比對（Exact Data Match, EDM）架構與實作設計書

> **對應排程**：**P2-9**（詳見 [implementation-roadmap.md](../01-overview/implementation-roadmap.md) 與 [backlog.md](../01-overview/backlog.md)）  
> **實作契約**：[ExactDataMatcherPort.java](../../src/main/java/com/dlp/application/port/out/ExactDataMatcherPort.java)（對應機敏分類 `SensitivityType.EXACT_DATA_MATCH`）  
> **參考標竿**：Google Cloud DLP Exact Match、Microsoft Purview Exact Data Match (EDM)、Forcepoint Fingerprinting。

---

## 1. 為什麼需要 EDM？（與 RE2/J、Aho-Corasick 的差異）

目前 L1 已具備 RE2/J 結構化規則與 Aho-Corasick 敏感詞典，但企業實務仍存在一個關鍵盲區：**「如何辨識外洩資料是不是本公司真實的 VIP 客戶、員工或核心資產編號，且同時不在 DLP 伺服器存放明文名單？」**

| 比較面向 | RE2/J 結構化規則 | Aho-Corasick 敏感詞典 | **Guava EDM 精準名單比對（P2-9）** |
| :--- | :--- | :--- | :--- |
| **回答的問題** | 「外觀與檢核碼像不像身分證／卡號？」 | 「有沒有出現特定機密標記或專案代號？」 | **「這筆資料是不是本公司真實名單裡的精準紀錄？」** |
| **明文儲存風險** | 無名單，僅存規則 | 詞庫通常為少數公開等級詞或專案代號 | **零明文儲存**：僅保存不可逆 **Salted SHA-256 雜湊指紋** |
| **適合規模** | 數十條格式規則 | 數百 ～ 數萬組短詞彙 | **數萬 ～ 數百萬筆**企業客戶／員工／保單／病歷／資產編號 |
| **誤報率與定級** | 需搭配上下文區分真假語境 | 泛用短詞可能誤報 | **極低誤報**；一旦命中即代表本公司真實紀錄外流（預設 `0.95` → `BLOCK`） |

---

## 2. 核心架構：雙階段雜湊查詢（BloomFilter + Exact Confirmation）

單純使用 BloomFilter 具備「**絕無假陰性（Zero False Negative）**、記憶體極省、查詢 $O(k)$ 約百奈秒」的優勢，但數學上存在極微小的假陽性率（False Positive Probability, `fpp`）。為兼顧效能與精準度，本模組設計為**雙階段查詢架構**：

```mermaid
flowchart LR
    subgraph Offline["離線／啟動期：名單指紋化（零明文落地）"]
        SRC["企業名單來源\n(預先雜湊指紋檔 .hashes 或 啟動期轉雜湊後丟棄明文)"]
        --> NORM1["1. 統一正規化\n(NFKC / 小寫 / 去分隔符)"]
        --> HASH1["2. Salted SHA-256\nSHA-256(salt + ':' + token)"]
        --> IDX["3. 寫入不可變快照 EdmSnapshot\n• Guava BloomFilter (第一道極速過濾)\n• 選配 Exact Hash Set (第二道零假陽性確認)"]
    end

    subgraph Runtime["掃描期：L1 毫秒級精準比對"]
        TXT["待檢純文字 / Tika 抽出文件文字"]
        --> CHK{"策略 enabledTypes\n包含 EXACT_DATA_MATCH?"}
        CHK -- "否" --> SKIP["零耗損略過"]
        CHK -- "是" --> TOK["EdmTokenizer 智慧分詞\n保留半開區間 [start, end)"]
        --> NORM2["統一正規化 + Salted SHA-256"]
        --> BF{"第一道：BloomFilter\nmightContain(hash)?"}
        BF -- "否 (99.9% 瞬間排除)" --> NEXT["下一個 Token"]
        BF -- "是" --> CONF{"第二道：啟用精準確認?\nhashSet.contains(hash)"}
        CONF -- "是 / 或純 BF 模式" --> MATCH["輸出純 DetectionMatch\n(EXACT_DATA_MATCH, span, 0.95)"]
        MATCH --> AD["ExactDataMatcherAdapter\n協調 DataMaskingEngine 產出零明文證據"]
    end

    IDX -. "AtomicReference 無鎖讀取" .-> BF
```

### 兩種執行模式切換

| 模式 | 內部結構 | 假陽性率 | 適用名單規模 |
| :--- | :--- | :---: | :--- |
| **精準確認模式（預設推薦）** | Guava `BloomFilter` + `Set<String>`（截斷 128-bit Hex 指紋） | **`0%`（零假陽性）** | 1 萬 ～ 50 萬筆（10 萬筆約佔 ~10 MB 記憶體） |
| **超大規模省記憶體模式** | 純 Guava `BloomFilter`（將 `fpp` 設為 `0.0001`） | `0.01%` | 100 萬筆以上超大名單（100 萬筆僅約 ~2.4 MB 記憶體） |

---

## 3. 安全與準確度關鍵設計

### 3.1 防彩虹表攻擊：強制加鹽雜湊（Salted SHA-256）
* **風險說明**：台灣國民身分證字號總可能組合僅約 $5.2 \times 10^8$ 筆、台灣手機號碼約 $10^8$ 筆。若使用**未加鹽**的純 `SHA-256(token)`，攻擊者一旦取得指紋檔即可在數分鐘內以離線彩虹表反推出全部客戶明文。
* **防禦機制**：
  * 固定採用 **`SHA-256(salt + ":" + normalizedToken)`**（編碼 `UTF-8`，輸出小寫十六進位字串）。
  * `salt` 透過外部環境變數（如 `DLP_EDM_SALT`）或秘密管理系統注入，**嚴禁硬編碼於程式碼或提交至 Git**。
  * 支援來源系統（CRM／HR）**端點預先加鹽雜湊後再匯入指紋清單**，確保客戶明文從頭到尾不進入 DLP 伺服器。

### 3.2 統一正規化（Normalization）防變形繞過
建置索引與執行掃描時必須經過**完全一致的 `EdmTokenNormalizer`**，避免攻擊者僅靠改大小寫、全形字或加連字號就繞過精準比對：
1. **Unicode NFKC 正規化**：將全形英數轉半形（例如 `Ａ１２３４５６７８９` → `A123456789`）。
2. **去除前後空白並統一轉小寫**（`Locale.ROOT`）：`a123456789` 與 `A123456789` 產生一致指紋。
3. **選配移除格式分隔符（`stripSeparators = true`）**：移除 `-` 與空白，使 `4532-0151-1283-0366`、`4532 0151 1283 0366`、`4532015112830366` 對應同一雜湊指紋。

### 3.3 智慧分詞與精準區間回報（`EdmTokenizer`）
為確保命中後可精準對齊 `DataMaskingEngine` 遮罩位置，分詞器須同時回傳 `rawToken` 與其在原文之半開區間 **`TextSpan(startIndex, endIndex)`**：
1. **英數與結構化識別碼分詞（預設啟用）**：
   * 抽取連續英數字與常見識別符號（如 Email `@.`、帶連字號單號／卡號 `VIP-2026-00881`、`4532-0151-1283-0366`），並支援**中英文無空白混排邊界**（例如 `"客戶A123456789請核對"` 可精準切出 `[2, 12)` 的 `"A123456789"`）。
   * 若單一 Token 含連字號（如 `4532-0151-1283-0366`），同時檢核完整字串（去分隔符後）以支援跨格式比對。
   * 過濾短於 `minTokenLength`（預設 `6` 字元）的常見短字，避免對 `"the"`、`"2026"` 等大量高頻短詞做無意義雜湊。
2. **中文短詞滑動視窗（CJK N-gram，預設關閉、選配啟用）**：
   * 若企業名單包含「純中文 VIP 客戶姓名或專案名稱」（例如 `王小明`、`陳大文`），可開啟 `enableCjkNgram = true`（預設長度 `2 ~ 4` 字元），針對連續中文字段產出滑動視窗候選詞進行精準指紋比對。
3. **防重疊去重**：同一字元區間僅回報一次最長命中，避免重複告警。

---

## 4. 六角形架構與套件落點（嚴守方案 A 零耦合原則）

延續既有架構規範（`engine/detection/*` 與 `engine/masking/` 徹底零耦合，統一由 `adapter/` 協調去敏證據）：

| 層級與套件 | 新增 / 修改元件 | 職責說明 |
| :--- | :--- | :--- |
| **`infrastructure/engine/shared/`** | `EdmIndexConfig.java` | 不可變設定模型（`enabled`、`salt`、`expectedInsertions`、`fpp`、`exactConfirmationEnabled`、`matchScore`、`minTokenLength`、`stripSeparators`、`enableCjkNgram`）。 |
| **`infrastructure/engine/detection/edm/`** | `EdmTokenNormalizer.java` | 統一 NFKC 正規化、去分隔符與 Salted SHA-256 指紋產生器。 |
| **`infrastructure/engine/detection/edm/`** | `EdmTokenizer.java` | 智慧分詞器，將文本切為具精準半開區間 `[start, end)` 之候選 Token。 |
| **`infrastructure/engine/detection/edm/`** | `BloomFilterEdmEngine.java` | 核心引擎（`DETECTOR_NAME = "edm-bloom-filter"`）；以 `AtomicReference<EdmSnapshot>` 持有 Guava `BloomFilter` 與選配精準雜湊 `Set`，**僅回傳純 `List<DetectionMatch>`**，支援執行期無鎖熱重建。 |
| **`infrastructure/adapter/`** | `ExactDataMatcherAdapter.java` | `@Component` 實作 `ExactDataMatcherPort`（自動覆蓋 `DlpOptionalPortConfig` No-op 預設實作），呼叫 `BloomFilterEdmEngine.scan(content)` 並複用 `DetectionFindingAssembler.toFindings(...)` 產出零明文 `DetectionFindingGottenResult`。 |
| **`config/`** | `DlpEdmProperties.java` | 綁定 `dlp.edm.*` 外部化設定，支援載入預先雜湊指紋清單（`prehashedFingerprints`）或本機測試名單（啟動載入時即刻轉為雜湊指紋，不保留明文）。 |
| **`config/`** | `DlpEngineConfig.java` | 註冊 `BloomFilterEdmEngine` Bean。 |

> **既有編排管線零改動**：[InspectTextCommandService.java](../../src/main/java/com/dlp/application/service/InspectTextCommandService.java#L318-L320) 已預先寫妥 `if (enabledTypes.contains(SensitivityType.EXACT_DATA_MATCH)) { findings.addAll(safeList(exactDataMatcherPort.detect(content))); }`，只要 `ExactDataMatcherAdapter` 註冊為 Bean 即自動併入純文字與檔案掃描雙管線！

---

## 5. 與既有偵測引擎的跨引擎協作範例

假設某策略門檻為 `0.40 / 0.70 / 0.90`，同時啟用 `TW_NATIONAL_ID` 與 `EXACT_DATA_MATCH`，且企業 VIP 名單中包含 `A123456789`（以加鹽雜湊指紋存於 EDM）：

| 輸入文本 | RE2/J 結果 | EDM 結果 | 階段四彙整與處置 |
| :--- | :---: | :---: | :--- |
| `"人員編號 B223456782 已核發"`<br>*(非 VIP 名單成員)* | `TW_NATIONAL_ID` (`0.80`) | 未命中 | `highestScore = 0.80` → **`MASK`**（部分遮罩放行） |
| `"人員編號 A123456789 已核發"`<br>*(命中企業 VIP 名單)* | `TW_NATIONAL_ID` (`0.80`) | **`EXACT_DATA_MATCH` (`0.95`)** | `highestScore = max(0.80, 0.95) = 0.95` → **直接升級 `BLOCK`**，稽核明細同時留存 `pattern-re2j` 與 `edm-bloom-filter` 兩筆去敏證據 |
| `"VIP 專案客編 VIP-2026-88991"`<br>*(非標準個資格式但命中 EDM)* | 未命中 | **`EXACT_DATA_MATCH` (`0.95`)** | `highestScore = 0.95` → **`BLOCK`**（彌補固定正則無法涵蓋之企業專屬編號） |

---

## 6. 外部化配置規劃（`application.yml`）

```yaml
dlp:
  edm:
    enabled: true
    salt: "${DLP_EDM_SALT:dev-local-edm-salt-change-in-prod}"
    expected-insertions: 100000
    fpp: 0.001
    exact-confirmation-enabled: true
    match-score: 0.95
    min-token-length: 6
    strip-separators: true
    enable-cjk-ngram: false
    # 正式環境推薦直接注入來源端預先加鹽雜湊完成之指紋（零明文接觸 DLP）
    prehashed-fingerprints: []
    # 本機開發／驗收示範用條目（啟動期立即轉為 Salted SHA-256 後即不再保留明文）
    seed-values: []
```

---

## 7. 效能與記憶體估算參考

| 企業名單筆數 | Guava `BloomFilter` (`fpp=0.001`) | 選配 Exact Hash `Set`（128-bit 截斷） | 單次 Token 查詢延遲 |
| :---: | :---: | :---: | :---: |
| `10,000` 筆 | ~18 KB | ~1.0 MB | < 1 微秒 |
| `100,000` 筆 | ~180 KB | ~10 MB | < 1 微秒 |
| `1,000,000` 筆 | ~1.8 MB（`fpp=0.0001` 約 ~2.4 MB） | ~100 MB *(百萬筆以上建議關閉二次 `Set`)* | < 1 微秒 |

---

## 8. 驗收標準與 BDD 測試計畫

實作完成後須具備以下單元與整合測試（皆採 Gherkin Javadoc）：
1. **`BloomFilterEdmEngineTests`（純引擎單元測試，無遮罩引擎相依）**：
   * 精準命中企業名單中的身分證、Email 與自訂 VIP 編號，且半開區間 `[startIndex, endIndex)` 精準還原原文。
   * **防變形繞過測試**：全形英數、大小寫變化、插入連字號（如 `4532-0151-1283-0366` vs `4532015112830366`）皆可正規化命中。
   * **零明文指紋載入測試**：直接匯入預先計算之 Salted SHA-256 指紋可正常比對命中，引擎內部無任何明文集合。
   * **選配 CJK N-gram 測試**：開啟中文滑動視窗時可命中名單中的純中文 VIP 姓名。
   * **零假陽性與停用短路測試**：不在名單中的隨機字串回傳空清單；引擎停用或空輸入短路回傳空清單。
2. **`InspectTextUseCaseTests` / `InspectDocumentUseCaseTests`（端對端整合測試）**：
   * 驗證策略未勾選 `EXACT_DATA_MATCH` 時不觸發 EDM。
   * 驗證命中 EDM 名單時，原屬 `MASK (0.80)` 之無上下文身分證自動由 EDM（`0.95`）主導升級為 **`BLOCK`**，且 H2 稽核明細記錄 `detector_name = edm-bloom-filter` 且 `masked_snippet` 零明文。
   * 驗證檔案上傳掃描（如 CSV / ZIP 含 VIP 編號）同樣自動觸發 EDM 攔截。
