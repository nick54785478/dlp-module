# L1 企業精準名單比對（EDM）功能測試與驗收指南

> **前置閱讀**：[本機啟動與 API 測試指南](./api-testing-guide.md) ｜ [L1 EDM 運作模式與維護手冊](../03-mechanism/edm-detection-mechanism.md) ｜ [L1 企業精準名單比對設計書](../02-architecture/exact-data-match-design.md) ｜ [檔案 DLP 測試指南](./document-testing-guide.md)  
> **測試目標**：驗證 Guava `BloomFilter` + Salted SHA-256 企業精準名單比對（`EXACT_DATA_MATCH`）的環境變數注入、策略開關隔離、防全形／大小寫／分隔符繞過正規化、跨引擎升級阻斷（`MASK 0.80` → `BLOCK 0.95`）、預先雜湊指紋載入、檔案上傳聯動與零明文稽核。

---

## 1. 測試前須知與啟動方式

1. **預設開箱狀態（免設環境變數即可直測）**：
   * `application.yml` 已內建本機開發／驗收預設測試名單（共 **5 筆**指紋），因預設策略 `policy-default-tw` **未勾選 `EXACT_DATA_MATCH`**，不會對既有一般掃描造成誤報：
     * `seed-values`（4 筆）：`A123456789`、`vip.ceo@corp.tw`、`VIP-2026-88991`、`4532015112830366`
     * `prehashed-fingerprints`（1 筆）：`655bdb2b009ec754780e186f51e01f741896f558781cfc5eb1b654f2cc9317fd`（對應 **`VIP-PREHASH-0001`** 以預設開發鹽 `dev-local-edm-salt-change-in-prod` 計算之 Salted SHA-256 指紋）
   * 直接啟動即可驗收下方全部劇本，啟動 Console 會印出 `indexedRecords=5`；正式環境務必透過環境變數覆寫 `DLP_EDM_SALT`、清空 `DLP_EDM_SEED_VALUES=""`，並改由 `DLP_EDM_PREHASHED_FINGERPRINTS` 注入正式指紋。

2. **方式 A：預設開箱或自訂覆寫啟動（透過 `DLP_EDM_SEED_VALUES`）**
   > 啟動期引擎會立刻將條目正規化並轉為 Salted SHA-256 指紋，記憶體中**不保留明文**。
   * **直接開箱啟動**（直接使用 `application.yml` 預設 5 筆測試指紋）：
     ```powershell
     .\mvnw.cmd spring-boot:run
     ```
   * **PowerShell 自訂覆寫啟動**（環境變數須與 `spring-boot:run` 在**同一個終端機視窗**設定）：
     ```powershell
     $env:DLP_EDM_SALT = "demo-enterprise-salt-2026"
     $env:DLP_EDM_PREHASHED_FINGERPRINTS = ""
     $env:DLP_EDM_SEED_VALUES = "A123456789,vip.ceo@corp.tw,VIP-2026-88991,4532015112830366"
     .\mvnw.cmd spring-boot:run
     ```
   * **IntelliJ IDEA / IDE 覆寫啟動**：在 `DlpModuleApplication` 的 **Run/Debug Configuration → Environment variables** 填入：
     ```text
     DLP_EDM_SALT=demo-enterprise-salt-2026;DLP_EDM_PREHASHED_FINGERPRINTS=;DLP_EDM_SEED_VALUES=A123456789,vip.ceo@corp.tw,VIP-2026-88991,4532015112830366
     ```
   * **啟動成功確認**：觀察 Console 啟動日誌應出現以下訊息（預設開箱為 `indexedRecords=5`，自訂方式 A 為 `indexedRecords=4`）：
     ```text
     [DLP-EDM] Initialized BloomFilterEdmEngine: enabled=true, indexedRecords=5, exactConfirmation=true, cjkNgram=false
     ```

3. **方式 B：正式環境零明文模式（外部先算好 Salted SHA-256 指紋，透過 `DLP_EDM_PREHASHED_FINGERPRINTS` 注入）**
   * 先於 PowerShell 離線計算 `VIP-2026-88991`（正規化為小寫去連字號 `vip202688991`）之加鹽雜湊指紋：
     ```powershell
     $salt = "demo-enterprise-salt-2026"
     $normalized = "vip202688991"
     $sha = [System.Security.Cryptography.SHA256]::Create()
     $bytes = [System.Text.Encoding]::UTF8.GetBytes("${salt}:${normalized}")
     $hash = -join ($sha.ComputeHash($bytes) | ForEach-Object { $_.ToString("x2") })
     Write-Host "Prehashed Fingerprint: $hash"

     $env:DLP_EDM_SALT = $salt
     $env:DLP_EDM_SEED_VALUES = ""
     $env:DLP_EDM_PREHASHED_FINGERPRINTS = $hash
     .\mvnw.cmd spring-boot:run
     ```

---

## 2. 步驟一：建立啟用 EDM 的測試策略

服務啟動後，透過 Swagger UI（`http://localhost:8080/swagger-ui.html`）或 `curl` 呼叫 **`POST /api/v1/dlp/policies`** 建立一套同時啟用 `TW_NATIONAL_ID` 與 `EXACT_DATA_MATCH` 的測試策略：

```json
{
  "name": "edm-vip-test-dlp",
  "description": "VIP 企業精準名單與結構化規則整合驗收策略",
  "enabled": true,
  "enabledTypes": ["TW_NATIONAL_ID", "EXACT_DATA_MATCH"],
  "auditThreshold": 0.4,
  "maskThreshold": 0.7,
  "blockThreshold": 0.9,
  "defaultAction": "MASK",
  "maskingMode": "PARTIAL_MASK"
}
```

* **預期結果**：HTTP **`201 Created`**。請記下回應中的 `policyId`（以下以 `<EDM_POLICY_ID>` 代表）。

---

## 3. 六大 API 實測劇本（以方式 A 啟動為例）

### 劇本一：策略未勾選 `EXACT_DATA_MATCH` 的開關隔離驗證

呼叫 **`POST /api/v1/dlp/inspections/text`**（不填 `policyId`，套用預設策略 `policy-default-tw`）：

```json
{
  "channel": "TEXT",
  "content": "人員編號 A123456789 已核發",
  "traceId": "edm-01-default-mask"
}
```

* **預期結果**：
  * `action`: **`"MASK"`**、`highestScore`: **`0.8`**、`processedContent`: `"人員編號 A12****789 已核發"`
  * `findings` 僅有 1 筆 `pattern-re2j`，EDM 未執行（零耗損略過）。

---

### 劇本二：跨引擎升級阻斷（無上下文身分證命中 VIP 名單：`MASK 0.80` → `BLOCK 0.95`）

送出**完全相同的文本**，但改帶 `<EDM_POLICY_ID>` 呼叫 **`POST /api/v1/dlp/inspections/text`**：

```json
{
  "policyId": "<EDM_POLICY_ID>",
  "channel": "AI_PROMPT",
  "content": "人員編號 A123456789 已核發",
  "traceId": "edm-02-vip-upgrade-block"
}
```

* **預期結果**：
  * `action`: **`"BLOCK"`**、`highestScore`: **`0.95`**、`processedContent`: **`null`**
  * `findings` 筆數為 **`2`**（決策擇最高分，明細取聯集全保留）：
    * `TW_NATIONAL_ID`（`score = 0.8`、`detectorName = "pattern-re2j"`、`maskedSnippet = "TW_NATIONAL_ID:A12****789"`）
    * `EXACT_DATA_MATCH`（`score = 0.95`、`detectorName = "edm-bloom-filter"`、`maskedSnippet = "EXACT_DATA_MATCH:A12****789"`）

---

### 劇本三：企業專屬 VIP 客編與高管信箱精準攔截

**驗證目標**：確認沒有固定國定格式的企業內部編號（`VIP-2026-88991`）可由 EDM 精準攔截。

```json
{
  "policyId": "<EDM_POLICY_ID>",
  "channel": "API_PAYLOAD",
  "content": "即將匯出客編VIP-2026-88991與高管信箱vip.ceo@corp.tw.",
  "traceId": "edm-03-custom-vip-code"
}
```

* **預期結果**：
  * `action`: **`"BLOCK"`**、`highestScore`: **`0.95`**、`processedContent`: **`null`**
  * `findings` 命中 2 筆 `EXACT_DATA_MATCH`（`VIP-2026-88991` 與 `vip.ceo@corp.tw`，尾端句點已自動裁剪不影響命中），且 `maskedSnippet` 不含原始明文。

---

### 劇本四：防變形繞過驗證（全形英數、小寫與空白分隔卡號）

```json
{
  "policyId": "<EDM_POLICY_ID>",
  "channel": "TEXT",
  "content": "全形Ａ１２３４５６７８９、小寫a123456789、卡號 4532 0151 1283 0366 確認",
  "traceId": "edm-04-normalization-evasion"
}
```

* **預期結果**：
  * `action`: **`"BLOCK"`**、`highestScore`: **`0.95`**
  * EDM 透過 NFKC 全形轉半形、小寫化與移除空白分隔符，3 種變形寫法**全數命中** `edm-bloom-filter`。

---

### 劇本五：非名單資料零誤報驗證（對照組）

```json
{
  "policyId": "<EDM_POLICY_ID>",
  "channel": "TEXT",
  "content": "普通會員 B223456782 與一般單號 VIP-2026-00000 結案",
  "traceId": "edm-05-non-member-no-fp"
}
```

* **預期結果**：
  * `EDM` 零命中（`B223456782` 與 `VIP-2026-00000` 皆不在名單中）。
  * 僅 `B223456782` 由 `pattern-re2j` 判為 **`MASK` (`0.8`)**，輸出 `"普通會員 B22****782 與一般單號 VIP-2026-00000 結案"`。

---

### 劇本六：檔案上傳掃描聯動 EDM ＋ 選配中文 VIP 姓名（CJK N-gram）

1. **使用現成範本檔驗證檔案掃描升級阻斷**：
   * 範本 [03-mask-pii-no-context.csv](./templates/03-mask-pii-no-context.csv) 內含 `A123456789` 與 `B223456782`。
   * 在預設策略下該 CSV 為 `MASK (0.80)`；改帶 `<EDM_POLICY_ID>` 上傳：
     ```bash
     curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?policyId=<EDM_POLICY_ID>&traceId=edm-06-csv-block" \
       -F "file=@doc/04-testing/templates/03-mask-pii-no-context.csv"
     ```
   * **預期結果**：因 `A123456789` 命中 VIP EDM 名單，整份 CSV 直接升級為 **`BLOCK` (`0.95`)**、`processedContent = null`。

2. **進階：測試純中文 VIP 姓名比對（開啟 `DLP_EDM_ENABLE_CJK_NGRAM`）**：
   ```powershell
   $env:DLP_EDM_ENABLE_CJK_NGRAM = "true"
   $env:DLP_EDM_SEED_VALUES = "陳大文"
   .\mvnw.cmd spring-boot:run
   ```
   * 建立啟用 `EXACT_DATA_MATCH` 之策略並送入 `"本日預計拜訪貴賓陳大文先生討論合約"` → 預期命中 `EXACT_DATA_MATCH`（`0.95` → **`BLOCK`**，`maskedSnippet`: `"EXACT_DATA_MATCH:***"`）。

---

## 4. H2 Console 零明文稽核驗證 SQL

開啟 `http://localhost:8080/h2-console` 連線至 `jdbc:h2:mem:testdb`，執行下列 SQL 驗證 EDM 命中皆已去敏落盤：

```sql
-- 1. 檢視本次 EDM 測試所有稽核主檔
SELECT TRACE_ID, CHANNEL, DISPOSITION_ACTION, HIGHEST_SCORE, FINDING_COUNT, DETECTED_MIME_TYPE
FROM DLP_INSPECTION_AUDIT
WHERE TRACE_ID LIKE 'edm-%'
ORDER BY INSPECTED_AT DESC;

-- 2. 檢視 EDM 明細與跨引擎來源歸因，確認 MASKED_SNIPPET 零明文
SELECT a.TRACE_ID, f.SENSITIVITY_TYPE, f.DETECTOR_NAME, f.CONFIDENCE_SCORE, f.START_INDEX, f.END_INDEX, f.MASKED_SNIPPET
FROM DLP_INSPECTION_FINDING f
JOIN DLP_INSPECTION_AUDIT a ON f.INSPECTION_ID = a.INSPECTION_ID
WHERE a.TRACE_ID LIKE 'edm-%'
ORDER BY a.INSPECTED_AT DESC, f.START_INDEX ASC;
```

---

## 5. 自動化測試回歸指令

無需啟動本機伺服器即可快速回歸 EDM 引擎與整合流程：

```powershell
# 1. 僅執行 EDM 引擎核心單元測試（毫秒級）
.\mvnw.cmd test "-Dtest=BloomFilterEdmEngineTests"

# 2. 執行涵蓋 EDM 之單元與純文字／檔案端對端整合測試
.\mvnw.cmd test "-Dtest=BloomFilterEdmEngineTests,InspectTextUseCaseTests,InspectDocumentUseCaseTests"
```

對應測試原始碼：
* [BloomFilterEdmEngineTests.java](../../src/test/java/com/dlp/infrastructure/engine/detection/edm/BloomFilterEdmEngineTests.java)
* [InspectTextUseCaseTests.java](../../src/test/java/com/dlp/application/service/InspectTextUseCaseTests.java)
* [InspectDocumentUseCaseTests.java](../../src/test/java/com/dlp/application/service/InspectDocumentUseCaseTests.java)

---

## 6. 驗收核對清單

- [ ] 透過環境變數 `DLP_EDM_SALT`、`DLP_EDM_SEED_VALUES` 或 `DLP_EDM_PREHASHED_FINGERPRINTS` 可免改碼載入指紋名單。
- [ ] 未勾選 `EXACT_DATA_MATCH` 之策略不會誤觸 EDM。
- [ ] 無上下文身分證命中 VIP 名單時，由 `MASK (0.80)` 升級為 `BLOCK (0.95)`，且明細同時保留 `pattern-re2j` 與 `edm-bloom-filter`。
- [ ] 全形英數、小寫與空白分隔卡號皆可經正規化命中，無法輕易變形繞過。
- [ ] 非名單資料零誤報；上傳內含 VIP 資料的 CSV 檔案可同步觸發 EDM 阻斷。
- [ ] H2 `DLP_INSPECTION_FINDING.MASKED_SNIPPET` 查無任何原始 VIP 明文。
