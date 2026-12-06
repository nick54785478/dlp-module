# 策略級規則覆寫與敏感詞典資料庫熱重載（P3-12）功能測試與驗收指南

> **前置閱讀**：[本機啟動與 API 測試指南](./api-testing-guide.md) ｜ [策略覆寫與詞典資料庫化設計書](../02-architecture/policy-override-and-dictionary-db-design.md) ｜ [L1 敏感詞典運作模式與維護手冊](../03-mechanism/dictionary-detection-mechanism.md) ｜ [持久化實體設計書](../02-architecture/persistence-entity-design.md)  
> **測試目標**：端對端驗證 P3-12 兩大免發版治理能力——**① 策略級規則覆寫**（`/api/v1/dlp/policies/{policyId}/rules`）之三段分數覆寫、上下文關鍵字空／非空語意、單項停用、刪除還原與策略間隔離；**② 敏感詞典資料庫化與無鎖熱重載**（`/api/v1/dlp/dictionary-keywords`）之啟動預載 10 內建詞、免重啟新增即阻斷、不分大小寫防重複、線上調分／停用、內建詞刪除保護與零明文稽核。

---

## 1. 測試前須知與啟動確認

1. **啟動本機服務**：
   ```powershell
   .\mvnw.cmd spring-boot:run
   ```
   * **Swagger UI**：`http://localhost:8080/swagger-ui.html`
   * **H2 Console**：`http://localhost:8080/h2-console`（JDBC URL：`jdbc:h2:mem:testdb`，Username：`sa`，Password 留空）

2. **啟動日誌檢查**：觀察 Console 應出現以下兩行初始化完成摘要（代表 12 條內建正則規則與 10 個內建敏感詞彙已冪等落盤並熱載入線上無鎖快照）：
   ```text
   [DLP-PATTERN] Default pattern rule initialization completed: newlySeeded=12, activeLoaded=12
   [DLP-DICTIONARY] Default dictionary initialization completed: newlySeeded=10, activeLoaded=10
   ```

3. **預載策略與覆寫配置須知**：
   * `policy-default-tw`（系統預設策略）：**預設零策略覆寫**，100% 繼承全域 `dlp_pattern_rule`（確保透過 `/api/v1/dlp/pattern-rules` 動態新增之跨國規則不受覆寫干擾），且**未勾選 `CUSTOM_KEYWORD`**。
   * `policy-ai-strict`（AI 嚴格防護策略）：啟動預載 **4 筆示範策略覆寫**（`rule-ai-strict-tw-id`、`rule-ai-strict-tw-ubn`、`rule-ai-strict-credit-card`、`rule-ai-strict-api-key`），可直接透過 `GET /api/v1/dlp/policies/policy-ai-strict/rules` 檢視。

---

## 2. Part A：策略級規則覆寫實測劇本（`/api/v1/dlp/policies/{policyId}/rules`）

### 步驟 A-0：檢視系統預載之示範策略覆寫

呼叫 **`GET /api/v1/dlp/policies/policy-ai-strict/rules`**：

* **預期結果**：HTTP **`200 OK`**，`totalCount: 4`，依序列出 `API_KEY`、`CREDIT_CARD`、`TW_NATIONAL_ID`、`TW_UNIFIED_BUSINESS_NO` 四筆嚴格評分覆寫設定。

---

### 步驟 A-1：建立測試用策略

呼叫 **`POST /api/v1/dlp/policies`** 建立一套用於覆寫驗證的獨立策略（門檻與預設策略相同，便於對照差異）：

```json
{
  "name": "override-demo-dlp",
  "description": "P3-12 策略級規則覆寫驗收策略",
  "enabled": true,
  "enabledTypes": ["TW_UNIFIED_BUSINESS_NO", "EMAIL", "TW_NATIONAL_ID"],
  "auditThreshold": 0.4,
  "maskThreshold": 0.7,
  "blockThreshold": 0.9,
  "defaultAction": "MASK",
  "maskingMode": "PARTIAL_MASK"
}
```

* **預期結果**：HTTP **`201 Created`**。請記下回應中的 `policyId`（以下以 `<OVR_POLICY_ID>` 代表）。

---

### 劇本 A-1：三段分數覆寫升級阻斷 ＋ 策略間隔離驗證

1. **基準對照（無覆寫）**：以預設策略（不帶 `policyId`）呼叫 **`POST /api/v1/dlp/inspections/text`**：
   ```json
   {
     "channel": "TEXT",
     "content": "單據 24536806 確認",
     "traceId": "p312-a1-default-before"
   }
   ```
   * **預期結果**：無上下文統編沿用全域預設分數 `0.30 + 0.30 = 0.60` → **`action: "AUDIT"`**、`highestScore: 0.6`。

2. **寫入策略覆寫**：呼叫 **`PUT /api/v1/dlp/policies/<OVR_POLICY_ID>/rules/TW_UNIFIED_BUSINESS_NO`**：
   ```json
   {
     "enabled": true,
     "baseScore": 0.55,
     "validationBoostScore": 0.40,
     "contextBoostScore": 0.05,
     "contextKeywords": ["專案代號"]
   }
   ```
   * **預期結果**：HTTP **`200 OK`**，回傳已儲存的 `ruleId`、`baseScore: 0.55`、`validationBoostScore: 0.4`。

3. **即時驗證升級為 `BLOCK`**：送出**完全相同的文本**，但指定 `<OVR_POLICY_ID>` 呼叫 **`POST /api/v1/dlp/inspections/text`**：
   ```json
   {
     "policyId": "<OVR_POLICY_ID>",
     "channel": "TEXT",
     "content": "單據 24536806 確認",
     "traceId": "p312-a1-override-block"
   }
   ```
   * **預期結果**：套用策略覆寫 `0.55 + 0.40 = 0.95 >= 0.90` → **`action: "BLOCK"`**、`highestScore: 0.95`、`processedContent: null`。

4. **確認策略隔離**：再次以預設策略（不帶 `policyId`）送出 `"單據 24536806 確認"` → 仍維持 **`action: "AUDIT"` (`0.6`)**，確認策略覆寫**完全不影響其他策略與全域規則**。

---

### 劇本 A-2：上下文關鍵字覆寫語意（空陣列 `[]` 沿用全域 vs 非空清單取代）

1. **空陣列 `[]`（僅調三段分數、沿用全域預設關鍵字）**：
   呼叫 **`PUT /api/v1/dlp/policies/<OVR_POLICY_ID>/rules/TW_UNIFIED_BUSINESS_NO`**：
   ```json
   {
     "enabled": true,
     "baseScore": 0.25,
     "validationBoostScore": 0.25,
     "contextBoostScore": 0.45,
     "contextKeywords": []
   }
   ```
   * 送出含全域關鍵字「統編」之文本 `"客戶統編 24536806 請查收"`（帶 `<OVR_POLICY_ID>`）：
     * **預期結果**：沿用全域關鍵字命中「統編」，分數 `0.25 + 0.25 + 0.45 = 0.95` → **`action: "BLOCK"`**。

2. **非空陣列 `["報銷單"]`（以部門專有詞取代全域預設關鍵字）**：
   呼叫 **`PUT /api/v1/dlp/policies/<OVR_POLICY_ID>/rules/TW_UNIFIED_BUSINESS_NO`**：
   ```json
   {
     "enabled": true,
     "baseScore": 0.25,
     "validationBoostScore": 0.25,
     "contextBoostScore": 0.45,
     "contextKeywords": ["報銷單"]
   }
   ```
   * 送出 `"報銷單 24536806 請查收"`（帶 `<OVR_POLICY_ID>`）→ 命中策略關鍵字「報銷單」→ **`action: "BLOCK"` (`0.95`)**。
   * 送出 `"客戶統編 24536806 請查收"`（帶 `<OVR_POLICY_ID>`）→ 全域詞「統編」已被取代故不加分，分數 `0.25 + 0.25 = 0.50` → **`action: "AUDIT"` (`0.5`)**。

---

### 劇本 A-3：單項停用（`enabled = false`）與刪除覆寫還原全域預設

1. **單項停用 `EMAIL`**：呼叫 **`PUT /api/v1/dlp/policies/<OVR_POLICY_ID>/rules/EMAIL`**：
   ```json
   {
     "enabled": false,
     "baseScore": 0.55,
     "validationBoostScore": 0.15,
     "contextBoostScore": 0.20,
     "contextKeywords": []
   }
   ```
   * 送出 `"聯絡方式 alice.chen@example.com 請確認"`（帶 `<OVR_POLICY_ID>`）→ **`action: "ALLOW"`**、`findings: []`（僅在 `<OVR_POLICY_ID>` 下略過 Email）。

2. **移除覆寫立即恢復全域預設**：呼叫 **`DELETE /api/v1/dlp/policies/<OVR_POLICY_ID>/rules/EMAIL`**：
   * **預期結果**：HTTP **`204 No Content`**。
   * 再次送出 `"聯絡方式 alice.chen@example.com 請確認"`（帶 `<OVR_POLICY_ID>`）→ 立即恢復沿用全域預設分數 `0.55 + 0.15 = 0.70` → **`action: "MASK"`**、`highestScore: 0.7`。

---

### 劇本 A-4：策略覆寫錯誤處理驗證（`400` / `404`）

| 測試項目 | 請求 | 預期 HTTP 狀態碼與錯誤碼 |
| :--- | :--- | :--- |
| 查詢不存在策略之覆寫 | `GET /api/v1/dlp/policies/policy-missing/rules` | `404 Not Found` / `DLP_POLICY_NOT_FOUND` |
| 重複刪除不存在之覆寫 | `DELETE /api/v1/dlp/policies/<OVR_POLICY_ID>/rules/EMAIL` | `404 Not Found` / `DLP_POLICY_RULE_NOT_FOUND` |
| 三段分數超出 `0.0 ~ 1.0` | `PUT` 傳入 `"baseScore": 1.5` | `400 Bad Request` / `DLP_VALIDATION_FAILED` |

---

## 3. Part B：敏感詞典資料庫化與無鎖熱重載實測劇本（`/api/v1/dlp/dictionary-keywords`）

### 步驟 B-0：檢視啟動預載 10 個內建敏感詞並建立詞典測試策略

1. 呼叫 **`GET /api/v1/dlp/dictionary-keywords?enabledOnly=true`**：
   * **預期結果**：HTTP **`200 OK`**，`totalCount: 10`，全數標記 `builtIn: true`、`category: "CLASSIFICATION"`（含 `dict-top-secret-zh`「極機密」`0.95`、`dict-internal-use-zh`「僅供內部使用」`0.75` 等）。
2. 呼叫 **`POST /api/v1/dlp/policies`** 建立一套啟用 `CUSTOM_KEYWORD` 的策略（記下回傳之 `<DICT_POLICY_ID>`）：
   ```json
   {
     "name": "dict-hotreload-demo-dlp",
     "description": "P3-12 敏感詞典無鎖熱重載驗收策略",
     "enabled": true,
     "enabledTypes": ["CUSTOM_KEYWORD"],
     "auditThreshold": 0.4,
     "maskThreshold": 0.7,
     "blockThreshold": 0.9,
     "defaultAction": "MASK",
     "maskingMode": "PARTIAL_MASK"
   }
   ```

---

### 劇本 B-1：免重啟新增機密併購專案代號並立即阻斷

1. **新增前基準**：呼叫 **`POST /api/v1/dlp/inspections/text`**（代入 `<DICT_POLICY_ID>`）：
   ```json
   {
     "policyId": "<DICT_POLICY_ID>",
     "channel": "AI_PROMPT",
     "content": "請彙整 Project-Orion 第二階段盡職調查進度。",
     "traceId": "p312-b1-before-create"
   }
   ```
   * **預期結果**：**`action: "ALLOW"`**、`findings: []`。

2. **新增自訂敏感詞並熱重載**：呼叫 **`POST /api/v1/dlp/dictionary-keywords`**：
   ```json
   {
     "keyword": "Project-Orion",
     "category": "PROJECT_CODE",
     "confidenceScore": 0.96,
     "description": "2026 機密併購專案代號",
     "enabled": true
   }
   ```
   * **預期結果**：HTTP **`201 Created`**，`builtIn: false`、`enabled: true`。請記下回應中的 `keywordId`（以下以 `<CUSTOM_KW_ID>` 代表）。

3. **不重啟立即驗證阻斷（含不分大小寫與零明文證據）**：
   * 再次送出同一段文本（甚至改寫為小寫 `"project-orion"`）至 **`POST /api/v1/dlp/inspections/text`**（帶 `<DICT_POLICY_ID>`）：
   * **預期結果**：
     * **`action: "BLOCK"`**、`highestScore: 0.96`、`processedContent: null`
     * `findings[0].sensitivityType`: `"CUSTOM_KEYWORD"`、`detectorName`: `"dictionary-aho-corasick"`
     * `findings[0].maskedSnippet`: `"CUSTOM_KEYWORD:Pro*******ion"`（**零明文證據**）。

---

### 劇本 B-2：不分大小寫防重複唯一性驗證（`409 Conflict`）

再次呼叫 **`POST /api/v1/dlp/dictionary-keywords`** 送入不同大小寫的相同詞彙：

```json
{
  "keyword": "  project-orion  ",
  "category": "PROJECT_CODE",
  "confidenceScore": 0.90,
  "description": "重複詞彙防呆測試",
  "enabled": true
}
```

* **預期結果**：HTTP **`409 Conflict`**，`errorCode: "DLP_DICTIONARY_KEYWORD_CONFLICT"`。

---

### 劇本 B-3：複合檢索、線上調分降級（`BLOCK` → `MASK`）與即時停用（`MASK` → `ALLOW`）

1. **複合檢索**：呼叫 **`GET /api/v1/dlp/dictionary-keywords?category=PROJECT_CODE&keyword=orion`**
   * **預期結果**：HTTP **`200 OK`**，`totalCount: 1`，精準命中 `Project-Orion`。
2. **線上調降分數為 `0.75`**：呼叫 **`PUT /api/v1/dlp/dictionary-keywords/<CUSTOM_KW_ID>`**：
   ```json
   {
     "category": "PROJECT_CODE",
     "confidenceScore": 0.75,
     "description": "專案進入內部試運營，調整為遮罩等級",
     "enabled": true
   }
   ```
   * 再掃描 `"請彙整 Project-Orion 第二階段盡職調查進度。"` → 立即由 `BLOCK` 改判 **`action: "MASK"` (`0.75`)**，`processedContent` 輸出 `"請彙整 Pro*******ion 第二階段盡職調查進度。"`。
3. **線上停用（`enabled = false`）**：呼叫 **`PUT /api/v1/dlp/dictionary-keywords/<CUSTOM_KW_ID>`** 將 `enabled` 設為 `false`：
   * 再掃描同一文本 → 立即自線上 `Trie` 快照移除，回復 **`action: "ALLOW"`**。

---

### 劇本 B-4：系統內建詞刪除保護（`400`）與自訂詞刪除（`204` → `404`）

1. **嘗試硬刪除內建詞 `dict-top-secret-zh`（極機密）**：
   * 呼叫 **`DELETE /api/v1/dlp/dictionary-keywords/dict-top-secret-zh`**
   * **預期結果**：HTTP **`400 Bad Request`**，`errorCode: "DLP_INVALID_ARGUMENT"`，訊息明確提示內建詞禁止硬刪除（請改以 `PUT` 停用）。
2. **刪除自訂詞 `<CUSTOM_KW_ID>`**：
   * 呼叫 **`DELETE /api/v1/dlp/dictionary-keywords/<CUSTOM_KW_ID>`** → HTTP **`204 No Content`**。
   * 再呼叫 **`GET /api/v1/dlp/dictionary-keywords/<CUSTOM_KW_ID>`** → HTTP **`404 Not Found`**，`errorCode: "DLP_DICTIONARY_KEYWORD_NOT_FOUND"`。

---

## 4. 一鍵 PowerShell 端對端驗收腳本

啟動本機服務（`http://localhost:8080`）後，於另一個 PowerShell 視窗執行以下腳本，可一次驗收 Part A（策略覆寫）與 Part B（詞典熱重載）核心流程：

```powershell
$base = "http://localhost:8080"
$utf8Json = "application/json; charset=utf-8"

Write-Host "=== [1] 建立策略覆寫測試策略 ===" -ForegroundColor Cyan
$ovrPolicy = Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/policies" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes(@'
{
  "name": "ps-p312-override-demo",
  "description": "PowerShell P3-12 覆寫測試策略",
  "enabled": true,
  "enabledTypes": ["TW_UNIFIED_BUSINESS_NO", "EMAIL"],
  "auditThreshold": 0.4,
  "maskThreshold": 0.7,
  "blockThreshold": 0.9,
  "defaultAction": "MASK",
  "maskingMode": "PARTIAL_MASK"
}
'@))
$ovrPolicyId = $ovrPolicy.policyId
Write-Host "Created override policyId: $ovrPolicyId"

Write-Host "=== [2] 覆寫統編計分為 0.95 並驗證 BLOCK ===" -ForegroundColor Cyan
Invoke-RestMethod -Method Put -Uri "$base/api/v1/dlp/policies/$ovrPolicyId/rules/TW_UNIFIED_BUSINESS_NO" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes(@'
{
  "enabled": true,
  "baseScore": 0.55,
  "validationBoostScore": 0.40,
  "contextBoostScore": 0.05,
  "contextKeywords": ["報銷單"]
}
'@)) | Out-Null

$scanBlock = Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/inspections/text" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes("{`"policyId`":`"$ovrPolicyId`",`"channel`":`"TEXT`",`"content`":`"單據 24536806 確認`",`"traceId`":`"ps-p312-ovr-block`"}"))
Write-Host "Override scan -> action=$($scanBlock.action), score=$($scanBlock.highestScore) (Expected: BLOCK / 0.95)"

Invoke-RestMethod -Method Delete -Uri "$base/api/v1/dlp/policies/$ovrPolicyId/rules/TW_UNIFIED_BUSINESS_NO" | Out-Null
$scanRestored = Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/inspections/text" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes("{`"policyId`":`"$ovrPolicyId`",`"channel`":`"TEXT`",`"content`":`"單據 24536806 確認`",`"traceId`":`"ps-p312-ovr-restored`"}"))
Write-Host "After delete override -> action=$($scanRestored.action), score=$($scanRestored.highestScore) (Expected: AUDIT / 0.6)"

Write-Host "=== [3] 詞典熱重載：新增 Project-Orion 並立即阻斷 ===" -ForegroundColor Cyan
$dictPolicy = Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/policies" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes(@'
{
  "name": "ps-p312-dict-demo",
  "description": "PowerShell P3-12 詞典熱重載測試策略",
  "enabled": true,
  "enabledTypes": ["CUSTOM_KEYWORD"],
  "auditThreshold": 0.4,
  "maskThreshold": 0.7,
  "blockThreshold": 0.9,
  "defaultAction": "MASK",
  "maskingMode": "PARTIAL_MASK"
}
'@))
$dictPolicyId = $dictPolicy.policyId

$kw = Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/dictionary-keywords" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes(@'
{
  "keyword": "Project-Orion",
  "category": "PROJECT_CODE",
  "confidenceScore": 0.96,
  "description": "PowerShell 測試併購代號",
  "enabled": true
}
'@))
$kwId = $kw.keywordId
Write-Host "Created custom keywordId: $kwId"

$dictBlock = Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/inspections/text" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes("{`"policyId`":`"$dictPolicyId`",`"channel`":`"AI_PROMPT`",`"content`":`"檢視 Project-Orion 財報`",`"traceId`":`"ps-p312-dict-block`"}"))
Write-Host "Hot-reloaded dictionary scan -> action=$($dictBlock.action), score=$($dictBlock.highestScore), snippet=$($dictBlock.findings[0].maskedSnippet) (Expected: BLOCK / 0.96)"

Invoke-RestMethod -Method Delete -Uri "$base/api/v1/dlp/dictionary-keywords/$kwId" | Out-Null
$dictAfterDelete = Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/inspections/text" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes("{`"policyId`":`"$dictPolicyId`",`"channel`":`"AI_PROMPT`",`"content`":`"檢視 Project-Orion 財報`",`"traceId`":`"ps-p312-dict-deleted`"}"))
Write-Host "After delete keyword -> action=$($dictAfterDelete.action) (Expected: ALLOW)"
```

---

## 5. H2 Console 資料表與零明文稽核驗證 SQL

開啟 `http://localhost:8080/h2-console` 連線至 `jdbc:h2:mem:testdb`，執行下列 SQL 檢視 6 張核心資料表中的策略覆寫、詞典持久化與零明文稽核落盤結果：

```sql
-- 1. 檢視所有策略級規則覆寫（含預載之 policy-ai-strict 四筆示範覆寫）
SELECT POLICY_ID, SENSITIVITY_TYPE, ENABLED, BASE_SCORE, VALIDATION_BOOST_SCORE, CONTEXT_BOOST_SCORE, CONTEXT_KEYWORDS
FROM DLP_POLICY_RULE
ORDER BY POLICY_ID, SENSITIVITY_TYPE;

-- 2. 檢視資料庫化敏感詞典（確認內建 10 詞 built_in=TRUE 與動態自訂詞）
SELECT KEYWORD_ID, KEYWORD, NORMALIZED_KEYWORD, CATEGORY, CONFIDENCE_SCORE, BUILT_IN, ENABLED
FROM DLP_DICTIONARY_KEYWORD
ORDER BY BUILT_IN DESC, NORMALIZED_KEYWORD ASC;

-- 3. 檢視本次 P3-12 測試產生之去敏稽核主檔與明細（確認零明文）
SELECT a.TRACE_ID, a.POLICY_ID, a.DISPOSITION_ACTION, a.HIGHEST_SCORE,
       f.SENSITIVITY_TYPE, f.DETECTOR_NAME, f.CONFIDENCE_SCORE, f.MASKED_SNIPPET
FROM DLP_INSPECTION_AUDIT a
LEFT JOIN DLP_INSPECTION_FINDING f ON a.INSPECTION_ID = f.INSPECTION_ID
WHERE a.TRACE_ID LIKE 'p312-%' OR a.TRACE_ID LIKE 'ps-p312-%'
ORDER BY a.INSPECTED_AT DESC, f.START_INDEX ASC;
```

---

## 6. 自動化測試回歸指令

無需手動啟動伺服器即可執行完整 P3-12 BDD 測試與全套回歸驗證：

```powershell
# 1. 僅執行 P3-12 策略覆寫與敏感詞典熱重載 UseCase 整合測試
.\mvnw.cmd test "-Dtest=PolicyRuleOverrideUseCaseTests,DictionaryKeywordUseCaseTests"

# 2. 併同驗證 REST API 端對端與 OpenAPI /v3/api-docs 路徑曝光
.\mvnw.cmd test "-Dtest=PolicyRuleOverrideUseCaseTests,DictionaryKeywordUseCaseTests,DlpRestApiTests"

# 3. 執行全專案 58 項單元與整合測試回歸
.\mvnw.cmd clean test
```

對應測試原始碼：
* [PolicyRuleOverrideUseCaseTests.java](../../src/test/java/com/dlp/application/service/PolicyRuleOverrideUseCaseTests.java)
* [DictionaryKeywordUseCaseTests.java](../../src/test/java/com/dlp/application/service/DictionaryKeywordUseCaseTests.java)
* [DlpRestApiTests.java](../../src/test/java/com/dlp/presentation/controller/DlpRestApiTests.java)

---

## 7. 驗收核對清單

- [ ] `GET /api/v1/dlp/policies/policy-ai-strict/rules` 可查回 4 筆預載示範覆寫；`policy-default-tw` 維持零覆寫以完整繼承全域正則規則。
- [ ] `PUT /api/v1/dlp/policies/{policyId}/rules/{sensitivityType}` 調高分數後立即生效（如 `AUDIT 0.60` → `BLOCK 0.95`），且不影響其他策略。
- [ ] 策略覆寫 `contextKeywords: []` 沿用全域預設關鍵字；非空清單則精準取代全域關鍵字。
- [ ] 策略覆寫 `enabled: false` 可於該策略單項停用分類；`DELETE` 移除覆寫後立即恢復全域預設。
- [ ] 啟動時 `DlpDefaultDictionaryInitializer` 自動預載 10 個內建敏感詞（`builtIn = true`）至 `dlp_dictionary_keyword` 並同步至 `AhoCorasickDictionaryEngine`。
- [ ] `POST /api/v1/dlp/dictionary-keywords` 新增自訂詞免重啟即於掃描觸發阻斷，重複大小寫回傳 `409 DLP_DICTIONARY_KEYWORD_CONFLICT`。
- [ ] `PUT` 調分或停用、`DELETE` 刪除自訂詞均立即反映於線上掃描結果；硬刪除內建詞回傳 `400 DLP_INVALID_ARGUMENT`。
- [ ] H2 `DLP_INSPECTION_FINDING.MASKED_SNIPPET` 查無任何原始敏感明文或自訂專案代號原文。
