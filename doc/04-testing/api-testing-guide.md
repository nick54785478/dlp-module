# DLP 模組 API 情境測試指引（端對端手動驗收手冊）

> 本文件設計一套貼近企業實務的驗收情境，帶領開發者或 QA 在本機啟動專案後，直接透過 **Swagger UI** 與 **H2 Console** 完整驗證 `DlpPolicyController` 與 `DlpInspectionController` 的所有核心能力。

---

## 1. 測試情境背景：某金融科技公司「客服與 AI 助手防外洩」上線驗收

假設公司即將推出內部 **AI 客服助手**，同時也要保護既有的 **業務 API** 與 **內網稽核觀測流程**。為了在正式上線前驗證 DLP 模組能正確區分風險並套用差異化處置，系統啟動時會透過 `DlpDefaultPolicyConfig` 與 `config/init/DlpSampleDataInitializer` 自動寫入 **3 套開箱即用的防護策略**：

| 策略 ID（`policyId`） | 策略名稱 | 三段門檻<br>（Audit / Mask / Block） | 遮罩模式 | 模擬業務角色 |
| :--- | :--- | :---: | :---: | :--- |
| `policy-default-tw` *(預設)* | `default-tw-dlp` | `0.40 / 0.70 / 0.90` | `PARTIAL_MASK` | 一般業務標準策略（省略 `policyId` 時自動套用） |
| `policy-ai-strict` | `ai-assistant-strict-dlp` | `0.30 / 0.50 / 0.75` | `FULL_REDACT` | **AI 對話嚴格策略**：低門檻全遮蔽、高風險直接阻斷 |
| `policy-internal-audit` | `internal-audit-hash-dlp` | `0.40 / 0.85 / 1.00` | `ONE_WAY_HASH` | **內網觀察期策略**：中低風險僅稽核、高風險單向雜湊 |

---

## 2. 啟動前準備

1. 在 IDE 啟動 `com.dlp.DlpModuleApplication`（或於專案根目錄執行 `.\mvnw.cmd spring-boot:run`）。
2. 開啟以下兩個本機介面：
   * **Swagger UI（互動測試 API）**：`http://localhost:8080/swagger-ui.html`
   * **H2 Console（檢視即時資料表）**：`http://localhost:8080/h2-console`
     * JDBC URL：`jdbc:h2:mem:dlp`
     * User Name：`sa`
     * Password：*(留空)*

---

## 3. 七大驗收測試劇本（依序操作）

### 劇本一：盤點系統啟動初始化之預設策略
**驗證目標**：確認 `config/init` 初始化器已寫入 3 套策略，且清單查詢與單筆查詢運作正常。

1. 呼叫 **`GET /api/v1/dlp/policies?enabledOnly=true`**
   * **預期結果**：HTTP `200 OK`，`totalCount` 為 `3`，包含 `policy-default-tw`、`policy-ai-strict`、`policy-internal-audit`。
2. 呼叫 **`GET /api/v1/dlp/policies/policy-ai-strict`**
   * **預期結果**：HTTP `200 OK`，回傳 `ai-assistant-strict-dlp`，門檻為 `0.3 / 0.5 / 0.75`，遮罩模式為 `FULL_REDACT`。

---

### 劇本二：一般非敏感對話放行（`ALLOW`）
**驗證目標**：確認正常業務文字不會誤報，且不會寫入多餘稽核告警。

* 呼叫 **`POST /api/v1/dlp/inspections/text`**
```json
{
  "channel": "TEXT",
  "content": "各位好，第三季系統架構審查會議改至明天下午三點於 302 會議室舉行。",
  "traceId": "demo-01-allow"
}
```
* **預期結果**：
  * HTTP `200 OK`
  * `action`: `"ALLOW"`、`highestScore`: `0.0`、`findings`: `[]`
  * `processedContent`: 與原輸入完全相同。
  * H2 查無 `trace_id = 'demo-01-allow'` 紀錄（放行不製造噪音）。

---

### 劇本三：三段式防誤報評分對比（同一組統編：`AUDIT` vs `BLOCK`）
**驗證目標**：驗證**「格式初篩 → 財政部 2023 統編檢核碼 → 上下文視窗加權」**如何避免把一般 8 碼單據誤殺阻斷，又能在出現「統編／發票」字眼時果斷攔截。

#### 3-A. 無上下文（僅觸發稽核告警 `AUDIT`）
* 呼叫 **`POST /api/v1/dlp/inspections/text`**
```json
{
  "channel": "API_PAYLOAD",
  "content": "批次作業編號 24536806 已執行完成",
  "traceId": "demo-02-audit"
}
```
* **預期結果**：
  * `action`: `"AUDIT"`、`highestScore`: `0.6`（0.30 初篩 + 0.30 檢核碼通過，無上下文）
  * `processedContent`: 維持原文不中斷業務。

#### 3-B. 具備上下文關鍵字（觸發高風險阻斷 `BLOCK`）
* 呼叫 **`POST /api/v1/dlp/inspections/text`**
```json
{
  "channel": "API_PAYLOAD",
  "content": "請開立公司發票，統一編號：24536806",
  "traceId": "demo-03-block-ubn"
}
```
* **預期結果**：
  * `action`: `"BLOCK"`、`highestScore`: `0.95`（額外加上 0.35 上下文權重，超過預設阻斷門檻 `0.90`）
  * `processedContent`: `null`（高風險內容直接阻斷）。

---

### 劇本四：無金鑰部分遮罩（`MASK`）與 H2「零明文稽核」查驗
**驗證目標**：驗證台灣身分證字號在未達阻斷門檻時自動部分遮罩，且**資料庫絕不殘留任何原始明文**。

1. 呼叫 **`POST /api/v1/dlp/inspections/text`**
```json
{
  "channel": "API_PAYLOAD",
  "content": "報到代碼 A123456789 已核發訪客證",
  "traceId": "demo-04-mask"
}
```
* **預期結果**：
  * `action`: `"MASK"`、`highestScore`: `0.8`（0.40 初篩 + 0.40 檢核碼通過）
  * `processedContent`: `"報到代碼 A12****789 已核發訪客證"`
  * `findings[0].maskedSnippet`: `"TW_NATIONAL_ID:A12****789"`（不含完整明文）。

2. **打開 H2 Console 驗證零明文落盤**：執行以下 SQL：
```sql
SELECT inspection_id, trace_id, policy_id, disposition_action, highest_score, finding_count, detected_types
FROM dlp_inspection_audit
ORDER BY inspected_at DESC;

SELECT finding_id, inspection_id, sensitivity_type, detector_name, confidence_score, masked_snippet
FROM dlp_inspection_finding
ORDER BY created_at DESC;
```
* **預期結果**：可看到 `demo-02-audit`、`demo-03-block-ubn`、`demo-04-mask` 三筆稽核主表與明細，且所有 `masked_snippet` 欄位完全不含 `A123456789` 或 `24536806` 完整明文。

---

### 劇本五：同一段文本切換 3 套策略，比較差異化防護效果
**驗證目標**：確認 `policyId` 切換能即時改變處置動作與遮罩方式。

以同一句話：`"客戶資料 A123456789，手機 0912-345-678，測試金鑰 sk-proj9X4kL2mN8pQ1rS7tV3wZ6yB0cD5fG"` 進行對照測試：

#### 5-A. 套用 AI 嚴格策略（`policy-ai-strict`，阻斷門檻 `0.75`）
```json
{
  "policyId": "policy-ai-strict",
  "channel": "AI_PROMPT",
  "content": "請幫我潤飾這份名單：A123456789，手機 0912-345-678",
  "traceId": "demo-05a-ai-strict"
}
```
* **預期結果**：`action`: `"BLOCK"`、`processedContent`: `null`（分數達 `0.80 >= 0.75`，直接擋下避免流出到外部 AI）。

#### 5-B. 套用 AI 嚴格策略測試純 Email（分數 `0.70` 落於 `[0.50, 0.75)` 全遮蔽區間）
```json
{
  "policyId": "policy-ai-strict",
  "channel": "AI_PROMPT",
  "content": "聯絡窗口為 alice.chen@example.com 請回信",
  "traceId": "demo-05b-ai-redact"
}
```
* **預期結果**：`action`: `"MASK"`、`processedContent`: `"聯絡窗口為 [REDACTED] 請回信"`（套用 `FULL_REDACT` 全遮蔽）。

#### 5-C. 套用內網觀察期策略（`policy-internal-audit`，遮罩門檻 `0.85`、阻斷 `1.00`、`ONE_WAY_HASH`）
```json
{
  "policyId": "policy-internal-audit",
  "channel": "API_PAYLOAD",
  "content": "測試金鑰 sk-proj9X4kL2mN8pQ1rS7tV3wZ6yB0cD5fG 已建立",
  "traceId": "demo-05c-hash"
}
```
* **預期結果**：`action`: `"MASK"`、`highestScore`: `0.9`（`0.85 <= 0.9 < 1.0`），金鑰被替換為不可逆雜湊格式 `[HASH:...]`！

---

### 劇本六：線上動態新增與更新策略（即時生效驗證）
**驗證目標**：驗證 `DlpPolicyController` 的建立、查詢與修改會立即影響後續掃描行為，不需重啟應用。

1. **建立客服專屬策略**：呼叫 **`POST /api/v1/dlp/policies`**
```json
{
  "name": "customer-service-chat-dlp",
  "description": "線上客服對話防外洩策略（僅保護信用卡與手機，採全遮蔽）",
  "enabled": true,
  "enabledTypes": ["CREDIT_CARD", "TW_MOBILE_PHONE"],
  "auditThreshold": 0.4,
  "maskThreshold": 0.65,
  "blockThreshold": 0.95,
  "defaultAction": "MASK",
  "maskingMode": "FULL_REDACT"
}
```
* **預期結果**：HTTP `201 Created`，記下回傳的 `policyId`（例如 `policy-xxxx...`）。

2. **立即以新策略掃描信用卡號**：呼叫 **`POST /api/v1/dlp/inspections/text`**（代入上一步取得的 `policyId`）
```json
{
  "policyId": "<貼上上一步取得的 policyId>",
  "channel": "TEXT",
  "content": "付款編號 4532-0151-1283-0366，請協助查詢",
  "traceId": "demo-06-custom-mask"
}
```
* **預期結果**：`action`: `"MASK"`、`processedContent`: `"付款編號 [REDACTED]，請協助查詢"`。

3. **調緊策略門檻為阻斷**：呼叫 **`PUT /api/v1/dlp/policies/{policyId}`**
```json
{
  "name": "customer-service-chat-dlp",
  "description": "升級為高風險信用卡即時阻斷",
  "enabled": true,
  "enabledTypes": ["CREDIT_CARD", "TW_MOBILE_PHONE"],
  "auditThreshold": 0.4,
  "maskThreshold": 0.6,
  "blockThreshold": 0.75,
  "defaultAction": "MASK",
  "maskingMode": "FULL_REDACT"
}
```
* **預期結果**：HTTP `200 OK`，接著重新送出步驟 2 的同一段信用卡文本 → 立刻改為回傳 **`BLOCK`**！

---

### 劇本七：防誤報排除與例外錯誤處理驗證
**驗證目標**：驗證演算法校驗／資訊熵過濾不會誤判假資料，以及 `GlobalExceptionHandler` 正確回傳標準 HTTP 錯誤碼。

1. **非法檢核碼與低熵假金鑰排除（應回傳 `ALLOW`）**：呼叫 **`POST /api/v1/dlp/inspections/text`**
```json
{
  "channel": "TEXT",
  "content": "假身分證 A123456788、假統編 12345678、假卡號 4532-0151-1283-0365、假金鑰 sk-aaaaaaaaaaaaaaaaaaaaaaaaaa、公網 8.8.8.8",
  "traceId": "demo-07-false-positive"
}
```
* **預期結果**：HTTP `200 OK`，`action`: `"ALLOW"`、`findings`: `[]`（全數被檢核碼、Luhn、Shannon Entropy 與私有網段規則過濾，零誤報！）。

2. **例外狀態碼檢查**：
   * `GET /api/v1/dlp/policies/policy-not-exist` → HTTP **`404 Not Found`**（`errorCode`: `"DLP_POLICY_NOT_FOUND"`）
   * `POST /api/v1/dlp/policies` 使用重複名稱 `"default-tw-dlp"` → HTTP **`409 Conflict`**（`errorCode`: `"DLP_POLICY_CONFLICT"`）
   * `POST /api/v1/dlp/policies` 傳入 `auditThreshold: 0.9, maskThreshold: 0.5, blockThreshold: 0.8` → HTTP **`400 Bad Request`**（`errorCode`: `"DLP_INVALID_ARGUMENT"`）
   * `POST /api/v1/dlp/inspections/text` 傳入 `{}` → HTTP **`400 Bad Request`**（`errorCode`: `"DLP_VALIDATION_FAILED"`）

---

### 劇本八：檔案上傳掃描、假副檔名識破與敏感詞典驗證（P1）
**驗證目標**：驗證 `POST /api/v1/dlp/inspections/document`（Apache Tika Magic Bytes + ZIP Bomb 防護）與 Aho-Corasick 敏感詞典偵測。  
> **開箱即用測試檔案**：本目錄已備妥 11 份涵蓋 TXT / CSV / HTML / PDF / ZIP / 假副檔名 / 深層巢狀 / 無害模擬 ZIP Bomb 之範本檔案，詳見 [templates/README.md](./templates/README.md)。

1. **上傳純文字或壓縮檔（含假副檔名）**：呼叫 **`POST /api/v1/dlp/inspections/document`**（`multipart/form-data`）
```bash
# 上傳一般文字檔（預期 ALLOW，detectedMimeType = text/plain）
curl -X POST http://localhost:8080/api/v1/dlp/inspections/document \
  -F "file=@meeting.txt" \
  -F "traceId=demo-08-doc-clean"

# 上傳偽裝為 .jpg 的含機敏 ZIP 檔（預期 detectedMimeType = application/zip、action = BLOCK）
curl -X POST http://localhost:8080/api/v1/dlp/inspections/document \
  -F "file=@avatar.jpg" \
  -F "traceId=demo-08-doc-zip"
```
* **安全上限錯誤碼**：
  * 空檔案 → HTTP **`400 Bad Request`**（`errorCode`: `"DLP_EMPTY_DOCUMENT"`）
  * 單檔超過 `dlp.extraction.max-file-size-bytes`（預設 10 MB）→ HTTP **`413`**（`errorCode`: `"DLP_FILE_TOO_LARGE"`）
  * 觸發 ZIP Bomb 膨脹比率、壓縮巢狀深度或條目數上限 → HTTP **`422`**（`errorCode`: `"DLP_ZIP_BOMB_DETECTED"` / `"DLP_MAX_NESTING_DEPTH_EXCEEDED"` / `"DLP_MAX_ARCHIVE_ENTRIES_EXCEEDED"`）

2. **驗證 Aho-Corasick 敏感詞典（`CUSTOM_KEYWORD`）**：
   * 建立一套於 `enabledTypes` 勾選 `"CUSTOM_KEYWORD"` 的策略後，送出 `"本報表僅供內部使用"`（`0.75` → `MASK`）與 `"極機密計畫書"`（`0.95` → `BLOCK`），回應明細 `detectorName` 為 `"dictionary-aho-corasick"`。

---

## 4. 驗收通過核對清單

- [ ] 啟動後 `GET /api/v1/dlp/policies` 可見 3 套預載策略，且 H2 `DLP_POLICY_RULE` 含 4 筆預設規則明細。
- [ ] 同一組統編在無上下文時為 `AUDIT`，具「統一編號／發票」上下文時為 `BLOCK`。
- [ ] `MASK` 依策略切換正確輸出部分遮罩（`A12****789`）、全遮蔽（`[REDACTED]`）與單向雜湊（`[HASH:...]`）。
- [ ] H2 `DLP_INSPECTION_AUDIT` 與 `DLP_INSPECTION_FINDING` 查無任何原始未遮罩明文。
- [ ] 假身分證、假統編、假卡號、低熵假金鑰與公網 IP 皆未造成誤報（`ALLOW`）。
- [ ] 上傳偽裝副檔名檔案可正確辨識真實 MIME 並攔截機敏內容；空檔／超大檔／ZIP Bomb 回傳 `400`／`413`／`422`。
- [ ] `400`、`404`、`409`、`413`、`422` 錯誤回應皆符合 `ErrorOccurredResource` 統一格式。
