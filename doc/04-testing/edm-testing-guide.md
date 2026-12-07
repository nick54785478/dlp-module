# L1 企業精準名單比對（EDM）與 DB 熱重載完整測試指南（P2-9 / BL-10）

> **前置閱讀**：[本機啟動與 API 測試指南](./api-testing-guide.md) ｜ [L1 EDM 運作模式與維護手冊](../03-mechanism/edm-detection-mechanism.md) ｜ [L1 企業精準名單比對設計書](../02-architecture/exact-data-match-design.md) ｜ [檔案 DLP 測試指南](./document-testing-guide.md)  
> **測試目標**：一站式完成「啟動 → 建立策略 → 透過 `/api/v1/dlp/edm-fingerprints` 零明文匯入測試指紋 → `POST /api/v1/dlp/inspections/text` 與檔案上傳掃描驗收 → 動態停用／刪除即時熱重載 → H2 零明文查驗」。

---

## 1. 啟動準備與預設狀態（零明文組態）

自 BL-10 起，**`application.yml` 已全面移除 `seed-values`（`DLP_EDM_SEED_VALUES`）明文欄位**，出廠維持嚴格零明文組態：

* 預設僅透過 `prehashed-fingerprints` 預載 **1 筆** 64 碼指紋（對應 `VIP-PREHASH-0001`，`builtIn=true`）。
* 預設 `dlp.edm.allow-raw-import: false`（正式環境安全預設：拒絕直接傳 `rawValue`，僅收 64 碼 Salted SHA-256 指紋）。
* 原 4 筆測試名單（`A123456789`、`vip.ceo@corp.tw`、`VIP-2026-88991`、`4532015112830366`）統一於下方 **步驟三** 透過 REST API 寫入資料庫並立即熱重載。

### 啟動指令

* **方式 A：預設正式零明文模式（推薦，`allow-raw-import=false`）**
  ```powershell
  .\mvnw.cmd spring-boot:run
  ```
* **方式 B：本機開發便利模式（選配開啟 `DLP_EDM_ALLOW_RAW_IMPORT=true`，允許 API 傳 `rawValue`，入庫前即刻單向雜湊且不落盤明文）**
  ```powershell
  $env:DLP_EDM_ALLOW_RAW_IMPORT = "true"
  .\mvnw.cmd spring-boot:run
  ```

啟動成功後 Console 應出現：

```text
[DLP-EDM] Default EDM fingerprint initialization completed: newlySeeded=1, activeLoaded=1
```

---

## 2. 步驟一：建立啟用 EDM 的測試策略

透過 Swagger UI（`http://localhost:8080/swagger-ui.html`）或 `curl` 呼叫 **`POST http://localhost:8080/api/v1/dlp/policies`** 建立一套同時啟用 `TW_NATIONAL_ID` 與 `EXACT_DATA_MATCH` 的測試策略（記下回傳的 `policyId`，以下以 `<EDM_POLICY_ID>` 代表）：

```bash
curl -X POST http://localhost:8080/api/v1/dlp/policies \
  -H "Content-Type: application/json" \
  -d '{
    "name": "edm-vip-test-dlp",
    "description": "VIP 企業精準名單與結構化規則整合驗收策略",
    "enabled": true,
    "enabledTypes": ["TW_NATIONAL_ID", "EXACT_DATA_MATCH"],
    "auditThreshold": 0.4,
    "maskThreshold": 0.7,
    "blockThreshold": 0.9,
    "defaultAction": "MASK",
    "maskingMode": "PARTIAL_MASK"
  }'
```

* **預期結果**：HTTP **`201 Created`**。

---

## 3. 步驟二：先驗證開箱預設指紋（免匯入直測）

尚未匯入任何自訂名單前，系統已預載 1 筆 64 碼預先雜湊指紋（`VIP-PREHASH-0001`）。直接呼叫 **`POST http://localhost:8080/api/v1/dlp/inspections/text`**：

```bash
curl -X POST http://localhost:8080/api/v1/dlp/inspections/text \
  -H "Content-Type: application/json" \
  -d '{
    "policyId": "<EDM_POLICY_ID>",
    "channel": "API_PAYLOAD",
    "content": "零明文預先雜湊測試編碼：VIP-PREHASH-0001",
    "traceId": "edm-00-prehashed-block"
  }'
```

* **預期結果**：
  * `action`: **`"BLOCK"`**、`highestScore`: **`0.95`**、`processedContent`: **`null`**
  * `findings` 命中 1 筆 `EXACT_DATA_MATCH`（`detectorName = "edm-bloom-filter"`）。

---

## 4. 步驟三：透過 API 批次匯入 4 筆測試名單（必填前置，供後續劇本使用）

> **重要**：因 `seed-values` 已自 `application.yml` 移除，請務必先執行本步驟將 4 筆測試指紋寫入 `dlp_edm_fingerprint` 並觸發無鎖熱重載，再往下執行第 5 節劇本一～七！

### 4.1 原 4 筆測試名單與預先計算 64 碼指紋對照（以預設鹽 `dev-local-edm-salt-change-in-prod` 計算）

| 原測試值（不送出、不落盤） | 正規化後字串 | 預先計算之 64 碼 Salted SHA-256 指紋 |
| :--- | :--- | :--- |
| `A123456789` | `a123456789` | `fbeb66a6dc71a33b6a1928b5e868a9700dfbf6da904cd18136e5ed5a2c500121` |
| `vip.ceo@corp.tw` | `vip.ceo@corp.tw` | `547b02e80a94a714ce971104869009631dd055f73a7b6dcdbd53b1761c7a3711` |
| `VIP-2026-88991` | `vip202688991` | `bdef829d312c5f8ef717b32092f9af7e10a67d9f21691a03e89f95a6936e6621` |
| `4532015112830366` | `4532015112830366` | `7a4074fc5026931d6cb790318fb582933b7c1d52f579272182cd5c42ad7987b2` |

### 4.2 匯入方式 A：零明文預先雜湊批次匯入（方式 A 預設啟動即可直接執行）

呼叫 **`POST http://localhost:8080/api/v1/dlp/edm-fingerprints/batch`**：

```bash
curl -X POST http://localhost:8080/api/v1/dlp/edm-fingerprints/batch \
  -H "Content-Type: application/json" \
  -d '{
    "datasetName": "VIP_CUSTOMERS",
    "skipDuplicates": true,
    "enabled": true,
    "items": [
      {
        "fingerprintHash": "fbeb66a6dc71a33b6a1928b5e868a9700dfbf6da904cd18136e5ed5a2c500121",
        "externalRefId": "CRM-VIP-ID-001",
        "maskedHint": "A12****789",
        "description": "VIP 測試身分證指紋"
      },
      {
        "fingerprintHash": "547b02e80a94a714ce971104869009631dd055f73a7b6dcdbd53b1761c7a3711",
        "externalRefId": "CRM-VIP-MAIL-002",
        "maskedHint": "vip***********.tw",
        "description": "高管信箱指紋"
      },
      {
        "fingerprintHash": "bdef829d312c5f8ef717b32092f9af7e10a67d9f21691a03e89f95a6936e6621",
        "externalRefId": "CRM-VIP-CODE-003",
        "maskedHint": "VIP********991",
        "description": "VIP 專案客編指紋"
      },
      {
        "fingerprintHash": "7a4074fc5026931d6cb790318fb582933b7c1d52f579272182cd5c42ad7987b2",
        "externalRefId": "CRM-VIP-CARD-004",
        "maskedHint": "453**********366",
        "description": "VIP 卡號指紋"
      }
    ]
  }'
```

* **預期結果**：HTTP **`201 Created`**，`importedCount: 4`、`skippedDuplicateCount: 0`、`totalActiveFingerprints: 5`；Console 立即印出 `[DLP-EDM] Reloaded BloomFilterEdmEngine snapshot: activeFingerprints=5`。

### 4.3 匯入方式 B（選配）：若以 `DLP_EDM_ALLOW_RAW_IMPORT=true` 啟動

亦可改以 `rawValue` 批次匯入（入庫前即刻單向雜湊並自動產出 `maskedHint`，資料庫絕不存明文）：

```json
{
  "datasetName": "VIP_CUSTOMERS",
  "skipDuplicates": true,
  "enabled": true,
  "items": [
    { "rawValue": "A123456789", "externalRefId": "CRM-VIP-ID-001", "description": "VIP 測試身分證" },
    { "rawValue": "vip.ceo@corp.tw", "externalRefId": "CRM-VIP-MAIL-002", "description": "高管信箱" },
    { "rawValue": "VIP-2026-88991", "externalRefId": "CRM-VIP-CODE-003", "description": "VIP 專案客編" },
    { "rawValue": "4532015112830366", "externalRefId": "CRM-VIP-CARD-004", "description": "VIP 卡號" }
  ]
}
```

---

## 5. 七大端對端 API 實測劇本（均承接步驟三已完成匯入）

### 劇本一：安全護欄與重複衝突驗證（`allow-raw-import=false` / `skipDuplicates`）

1. **預設關閉原值匯入時嘗試送 `rawValue`**（限方式 A 啟動）：
   ```bash
   curl -X POST http://localhost:8080/api/v1/dlp/edm-fingerprints \
     -H "Content-Type: application/json" \
     -d '{"rawValue":"SECRET-TEST-9999","datasetName":"VIP_CUSTOMERS","enabled":true}'
   ```
   * **預期結果**：HTTP **`400 Bad Request`**，`errorCode: "DLP_INVALID_ARGUMENT"`（訊息提示 `allow-raw-import=false`）。
2. **重複匯入檢核**：重送步驟三批次請求，若 `skipDuplicates: true` 回傳 `201`（`importedCount: 0, skippedDuplicateCount: 4`）；改設 `skipDuplicates: false` 則回傳 HTTP **`409 Conflict`**（`DLP_EDM_FINGERPRINT_CONFLICT`）。

---

### 劇本二：策略開關隔離 vs 跨引擎升級阻斷（`MASK 0.80` → `BLOCK 0.95`）

1. **預設策略未勾選 `EXACT_DATA_MATCH`（不帶 `policyId`）**：
   ```bash
   curl -X POST http://localhost:8080/api/v1/dlp/inspections/text \
     -H "Content-Type: application/json" \
     -d '{
       "channel": "TEXT",
       "content": "人員編號 A123456789 已核發",
       "traceId": "edm-01-default-mask"
     }'
   ```
   * **預期結果**：`action: "MASK"`、`highestScore: 0.8`、`processedContent: "人員編號 A12****789 已核發"`，僅有 1 筆 `pattern-re2j`（EDM 零耗損略過）。

2. **改帶 `<EDM_POLICY_ID>` 送出完全相同文本**：
   ```bash
   curl -X POST http://localhost:8080/api/v1/dlp/inspections/text \
     -H "Content-Type: application/json" \
     -d '{
       "policyId": "<EDM_POLICY_ID>",
       "channel": "AI_PROMPT",
       "content": "人員編號 A123456789 已核發",
       "traceId": "edm-02-vip-upgrade-block"
     }'
   ```
   * **預期結果**：`action: "BLOCK"`、`highestScore: 0.95`、`processedContent: null`，`findings` 同時保留 `pattern-re2j`（`0.8`）與 `edm-bloom-filter`（`0.95`）兩筆去敏證據。

---

### 劇本三：企業專屬 VIP 客編與高管信箱精準攔截

```bash
curl -X POST http://localhost:8080/api/v1/dlp/inspections/text \
  -H "Content-Type: application/json" \
  -d '{
    "policyId": "<EDM_POLICY_ID>",
    "channel": "API_PAYLOAD",
    "content": "即將匯出客編VIP-2026-88991與高管信箱vip.ceo@corp.tw.",
    "traceId": "edm-03-custom-vip-code"
  }'
```

* **預期結果**：`action: "BLOCK"`、`highestScore: 0.95`、`processedContent: null`，命中 2 筆 `EXACT_DATA_MATCH`（尾端句點已自動裁剪不影響命中）且 `maskedSnippet` 不含原文。

---

### 劇本四：防變形繞過驗證（全形英數、小寫與空白分隔卡號）

```bash
curl -X POST http://localhost:8080/api/v1/dlp/inspections/text \
  -H "Content-Type: application/json" \
  -d '{
    "policyId": "<EDM_POLICY_ID>",
    "channel": "TEXT",
    "content": "全形Ａ１２３４５６７８９、小寫a123456789、卡號 4532 0151 1283 0366 確認",
    "traceId": "edm-04-normalization-evasion"
  }'
```

* **預期結果**：`action: "BLOCK"`、`highestScore: 0.95`，經 NFKC 全形轉半形、小寫化與去空白分隔符後，3 種變形寫法**全數命中** `edm-bloom-filter`。

---

### 劇本五：非名單資料零誤報驗證（對照組）

```bash
curl -X POST http://localhost:8080/api/v1/dlp/inspections/text \
  -H "Content-Type: application/json" \
  -d '{
    "policyId": "<EDM_POLICY_ID>",
    "channel": "TEXT",
    "content": "普通會員 B223456782 與一般單號 VIP-2026-00000 結案",
    "traceId": "edm-05-non-member-no-fp"
  }'
```

* **預期結果**：EDM 零命中；僅 `B223456782` 由 `pattern-re2j` 判為 **`MASK` (`0.8`)**，輸出 `"普通會員 B22****782 與一般單號 VIP-2026-00000 結案"`。

---

### 劇本六：分頁檢索、動態停用／刪除即時熱重載與內建種子防刪

1. **分頁檢索取得 `VIP-2026-88991` 之 `fingerprintId`**（記為 `<FP_ID>`）：
   ```bash
   curl "http://localhost:8080/api/v1/dlp/edm-fingerprints?datasetName=VIP_CUSTOMERS&enabledOnly=true&keyword=CRM-VIP-CODE&page=0&size=20"
   ```
2. **透過 `PUT` 停用該指紋（免重啟立即自 `BloomFilter` 移除）**：
   ```bash
   curl -X PUT http://localhost:8080/api/v1/dlp/edm-fingerprints/<FP_ID> \
     -H "Content-Type: application/json" \
     -d '{
       "datasetName": "VIP_CUSTOMERS",
       "externalRefId": "CRM-VIP-CODE-003",
       "maskedHint": "VIP********991",
       "description": "測試停用即時熱移除",
       "enabled": false
     }'
   ```
   * 再呼叫 `POST http://localhost:8080/api/v1/dlp/inspections/text` 送入 `"外送客編 VIP-2026-88991"`（帶 `<EDM_POLICY_ID>`）→ 立即改為 **`action: "ALLOW"`**！
3. **刪除自訂指紋與內建種子防硬刪保護**：
   * `curl -X DELETE http://localhost:8080/api/v1/dlp/edm-fingerprints/<FP_ID>` → HTTP **`204 No Content`**；再 `GET /<FP_ID>` 回傳 **`404 Not Found`**（`DLP_EDM_FINGERPRINT_NOT_FOUND`）。
   * 嘗試刪除 `GET /api/v1/dlp/edm-fingerprints?datasetName=DEFAULT_SEED` 查出之 `builtIn=true` 種子 → HTTP **`400 Bad Request`**（系統預載指紋禁止硬刪除，僅能透過 `PUT` 停用）。

---

### 劇本七：檔案上傳掃描聯動 EDM ＋ 選配中文 VIP 姓名（CJK N-gram）

1. **上傳現成範本檔驗證檔案掃描升級阻斷**（範本 [03-mask-pii-no-context.csv](./templates/03-mask-pii-no-context.csv) 含 `A123456789`）：
   ```bash
   curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?policyId=<EDM_POLICY_ID>&traceId=edm-06-csv-block" \
     -F "file=@doc/04-testing/templates/03-mask-pii-no-context.csv"
   ```
   * **預期結果**：因 `A123456789` 命中 VIP EDM 名單，原 `MASK (0.80)` 升級為 **`BLOCK` (`0.95`)**、`processedContent = null`。

2. **進階：測試純中文 VIP 姓名比對（開啟 `DLP_EDM_ENABLE_CJK_NGRAM=true` 並透過 API 新增指紋）**：
   ```powershell
   $env:DLP_EDM_ENABLE_CJK_NGRAM = "true"
   .\mvnw.cmd spring-boot:run
   ```
   * 呼叫 **`POST http://localhost:8080/api/v1/dlp/edm-fingerprints`** 寫入「`陳大文`」之預先計算 64 碼指紋：
     ```bash
     curl -X POST http://localhost:8080/api/v1/dlp/edm-fingerprints \
       -H "Content-Type: application/json" \
       -d '{
         "fingerprintHash": "964966dd5a5c639fed0a522a981e6dae3f996ba3a31858de54e30214776e85fe",
         "datasetName": "VIP_NAMES_ZH",
         "maskedHint": "陳*文",
         "description": "VIP 中文姓名測試指紋",
         "enabled": true
       }'
     ```
   * 再呼叫 **`POST http://localhost:8080/api/v1/dlp/inspections/text`**（帶 `<EDM_POLICY_ID>`）：
     ```bash
     curl -X POST http://localhost:8080/api/v1/dlp/inspections/text \
       -H "Content-Type: application/json" \
       -d '{
         "policyId": "<EDM_POLICY_ID>",
         "channel": "TEXT",
         "content": "本日預計拜訪貴賓陳大文先生討論合約",
         "traceId": "edm-06-cjk-name-block"
       }'
     ```
   * **預期結果**：命中 `EXACT_DATA_MATCH`（`0.95` → **`BLOCK`**，`maskedSnippet`: `"EXACT_DATA_MATCH:***"`）。

---

## 6. H2 Console 零明文資料庫查驗 SQL

開啟 `http://localhost:8080/h2-console` 連線至 `jdbc:h2:mem:testdb`（User：`sa`，Password 留空），同時驗證指紋表與稽核表皆零明文：

```sql
-- 1. 檢視 EDM 指紋庫：僅見 64 碼雜湊與去敏提示，絕無任何明文與鹽值
SELECT FINGERPRINT_ID, DATASET_NAME, EXTERNAL_REF_ID, MASKED_HINT,
       LEFT(FINGERPRINT_HASH, 16) AS HASH_PREFIX, BUILT_IN, ENABLED
FROM DLP_EDM_FINGERPRINT
ORDER BY BUILT_IN DESC, DATASET_NAME, FINGERPRINT_ID;

-- 2. 檢視本次 EDM 測試所有稽核主檔
SELECT TRACE_ID, CHANNEL, DISPOSITION_ACTION, HIGHEST_SCORE, FINDING_COUNT, DETECTED_MIME_TYPE
FROM DLP_INSPECTION_AUDIT
WHERE TRACE_ID LIKE 'edm-%'
ORDER BY INSPECTED_AT DESC;

-- 3. 檢視 EDM 明細與跨引擎來源歸因，確認 MASKED_SNIPPET 零明文
SELECT a.TRACE_ID, f.SENSITIVITY_TYPE, f.DETECTOR_NAME, f.CONFIDENCE_SCORE, f.START_INDEX, f.END_INDEX, f.MASKED_SNIPPET
FROM DLP_INSPECTION_FINDING f
JOIN DLP_INSPECTION_AUDIT a ON f.INSPECTION_ID = a.INSPECTION_ID
WHERE a.TRACE_ID LIKE 'edm-%'
ORDER BY a.INSPECTED_AT DESC, f.START_INDEX ASC;
```

---

## 7. PowerShell 一鍵完整驗收腳本

啟動服務後直接於 PowerShell 執行，一次完成「建立策略 → 離線算 4 筆雜湊 → `/batch` 匯入 → `inspections/text` 驗證阻斷」：

```powershell
$base = "http://localhost:8080"
$salt = "dev-local-edm-salt-change-in-prod"

function Get-EdmHash([string]$raw) {
    $norm = ($raw.Trim().ToLowerInvariant() -replace '[-\s]', '')
    $sha = [System.Security.Cryptography.SHA256]::Create()
    $bytes = [System.Text.Encoding]::UTF8.GetBytes("${salt}:${norm}")
    return -join ($sha.ComputeHash($bytes) | ForEach-Object { $_.ToString("x2") })
}

# 1. 建立啟用 EDM 之策略
$policy = Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/policies" -ContentType "application/json; charset=utf-8" -Body (@{
    name = "edm-ps-verify-$(Get-Random)"
    description = "PowerShell EDM 一鍵驗收策略"
    enabled = $true
    enabledTypes = @("TW_NATIONAL_ID", "EXACT_DATA_MATCH")
    auditThreshold = 0.4; maskThreshold = 0.7; blockThreshold = 0.9
    defaultAction = "MASK"; maskingMode = "PARTIAL_MASK"
} | ConvertTo-Json)

# 2. 離線計算 4 筆指紋並透過 /batch 零明文匯入並熱重載
$batchReq = @{
    datasetName = "VIP_CUSTOMERS"
    skipDuplicates = $true
    enabled = $true
    items = @(
        @{ fingerprintHash = (Get-EdmHash "A123456789");       externalRefId = "PS-01"; maskedHint = "A12****789" },
        @{ fingerprintHash = (Get-EdmHash "vip.ceo@corp.tw");  externalRefId = "PS-02"; maskedHint = "vip***********.tw" },
        @{ fingerprintHash = (Get-EdmHash "VIP-2026-88991");   externalRefId = "PS-03"; maskedHint = "VIP********991" },
        @{ fingerprintHash = (Get-EdmHash "4532015112830366"); externalRefId = "PS-04"; maskedHint = "453**********366" }
    )
} | ConvertTo-Json -Depth 4
$imported = Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/edm-fingerprints/batch" -ContentType "application/json; charset=utf-8" -Body $batchReq
Write-Host "Batch Imported:" ($imported | ConvertTo-Json -Compress)

# 3. 呼叫 POST /api/v1/dlp/inspections/text 驗證熱重載即刻阻斷
$scan = Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/inspections/text" -ContentType "application/json; charset=utf-8" -Body (@{
    policyId = $policy.policyId
    channel = "API_PAYLOAD"
    content = "人員編號 A123456789，客編 VIP-2026-88991，卡號 4532 0151 1283 0366"
    traceId = "edm-ps-verify"
} | ConvertTo-Json)
Write-Host "Scan Action: $($scan.action), Score: $($scan.highestScore), Findings: $($scan.findings.Count)"
```

---

## 8. 自動化測試回歸指令

```powershell
# 1. 執行 EDM 引擎、DB UseCase、REST API 與屬性綁定全套專項測試
.\mvnw.cmd test "-Dtest=BloomFilterEdmEngineTests,EdmFingerprintUseCaseTests,DlpEdmFingerprintControllerTests,DlpEdmPropertiesBindingTests"

# 2. 執行全專案 79 項單元與整合測試回歸
.\mvnw.cmd clean test
```

對應測試原始碼：
* [BloomFilterEdmEngineTests.java](../../src/test/java/com/dlp/infrastructure/engine/detection/edm/BloomFilterEdmEngineTests.java)
* [EdmFingerprintUseCaseTests.java](../../src/test/java/com/dlp/application/service/EdmFingerprintUseCaseTests.java)
* [DlpEdmFingerprintControllerTests.java](../../src/test/java/com/dlp/presentation/controller/DlpEdmFingerprintControllerTests.java)
* [DlpEdmPropertiesBindingTests.java](../../src/test/java/com/dlp/config/properties/DlpEdmPropertiesBindingTests.java)

---

## 9. 驗收核對清單

- [ ] `application.yml` 已無任何 `seed-values` 明文設定，預設僅預載 1 筆 64 碼指紋且 `allow-raw-import=false`。
- [ ] `POST /api/v1/dlp/edm-fingerprints/batch` 匯入 4 筆指紋後無須重啟即觸發無鎖 `BloomFilter` 熱重載。
- [ ] 未勾選 `EXACT_DATA_MATCH` 之策略不會誤觸 EDM；勾選時無上下文身分證由 `MASK (0.80)` 升級為 `BLOCK (0.95)`。
- [ ] 全形英數、小寫與空白分隔卡號皆可經正規化命中；非名單資料零誤報。
- [ ] `PUT` 停用或 `DELETE` 刪除自訂指紋後立即放行；系統預載 `builtIn=true` 指紋禁止硬刪除（回 400）。
- [ ] 上傳含 VIP 資料之 CSV 檔案可同步觸發 EDM 阻斷；H2 `DLP_EDM_FINGERPRINT` 與 `DLP_INSPECTION_FINDING` 查無任何原始明文。
