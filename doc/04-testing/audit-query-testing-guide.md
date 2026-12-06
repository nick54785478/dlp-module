# 去敏稽核紀錄檢索與統計 API（P3-13）功能測試與驗收指南

> **前置閱讀**：[本機啟動與 API 測試指南](./api-testing-guide.md) ｜ [持久化實體設計書](../02-architecture/persistence-entity-design.md) ｜ [純文字掃描機制與維護手冊](../03-mechanism/text-inspection-mechanism-maintenance.md)  
> **測試目標**：驗證 P3-13 三個唯讀去敏稽核端點——**① 分頁與多條件檢索**（`GET /api/v1/dlp/audits`）、**② 單筆事件與去敏命中明細查詢**（`GET /api/v1/dlp/audits/{inspectionId}`）、**③ 多維度風險統計摘要**（`GET /api/v1/dlp/audits/statistics`），並確認嚴格遵守**零明文原則**與完整參數邊界錯誤對應（`400 / 404`）。

---

## 1. 測試前須知與啟動方式

1. **啟動本機服務**：
   ```powershell
   .\mvnw.cmd spring-boot:run
   ```
   * **Swagger UI**：`http://localhost:8080/swagger-ui.html`（展開 **「DLP 去敏稽核查詢與統計」** 標籤）
   * **H2 Console**：`http://localhost:8080/h2-console`（JDBC URL：`jdbc:h2:mem:testdb`，Username：`sa`，Password 留空）

2. **零明文與非放行落盤原則**：
   * 只有非放行事件（`AUDIT`、`MASK`、`DELEGATE_ENCRYPT`、`BLOCK`）會寫入 `dlp_inspection_audit` 與 `dlp_inspection_finding`；正常 `ALLOW` 事件不落盤。
   * 所有查詢 API 皆為唯讀（Read-only），且回傳欄位僅包含去敏摘要與 `maskedSnippet`（例如 `TW_NATIONAL_ID:A12****789`、`CUSTOM_KEYWORD:***`），**絕不回傳任何原始敏感明文**。

---

## 2. 步驟一：建立測試用稽核樣本事件

先呼叫 **`POST /api/v1/dlp/inspections/text`** 依序產生 1 筆 `ALLOW`（對照組）與 3 筆不同處置動作之非放行事件：

| 請求編號 | `channel` | `content` | `traceId` | 預期處置與落盤 |
| :---: | :--- | :--- | :--- | :--- |
| 1 | `TEXT` | `明天下午兩點產品週會，無敏感個資。` | `p313-allow-01` | `ALLOW`（**不落盤**） |
| 2 | `TEXT` | `單據 24536806 確認` | `p313-audit-01` | `AUDIT`（`0.60`，落盤 1 筆明細） |
| 3 | `API_PAYLOAD` | `員工編號 A123456789 核對完成` | `p313-mask-01` | `MASK`（`0.80`，落盤 1 筆明細） |
| 4 | `AI_PROMPT` | `客戶身分證字號 A123456789，統編 24536806` | `p313-block-01` | `BLOCK`（`1.00`，落盤 2 筆明細；請記下回應中的 `<BLOCK_INSPECTION_ID>`） |

---

## 3. 四大 API 實測劇本

### 劇本一：分頁與複合條件檢索（`GET /api/v1/dlp/audits`）

1. **分頁驗證（依 `inspectedAt DESC` 由新至舊排序）**：
   * 呼叫 **`GET /api/v1/dlp/audits?page=0&size=2`**
   * **預期結果**：HTTP **`200 OK`**，`totalCount: 3`（確認 `p313-allow-01` 未落盤）、`totalPages: 2`、`items` 長度為 `2`，且清單中每筆 `findings` 皆為空陣列 `[]`（輕量摘要）。
   * 呼叫 **`GET /api/v1/dlp/audits?page=1&size=2`** → 回傳剩餘 1 筆（`p313-audit-01`）。

2. **多條件精準篩選**：
   * 依 `traceId`：`GET /api/v1/dlp/audits?traceId=p313-mask-01` → 精準回傳 `1` 筆（`action: "MASK"`、`channel: "API_PAYLOAD"`）。
   * 依 `action` 與 `channel`：`GET /api/v1/dlp/audits?action=BLOCK&channel=AI_PROMPT` → 命中 `p313-block-01`。
   * 依 `sensitivityType`：`GET /api/v1/dlp/audits?sensitivityType=TW_UNIFIED_BUSINESS_NO` → 命中 `p313-audit-01` 與 `p313-block-01` 共 `2` 筆。
   * 依 UTC 時間區間：`GET /api/v1/dlp/audits?from=2026-01-01T00:00:00Z&to=2026-12-31T23:59:59Z` → 命中區間內全部紀錄。

---

### 劇本二：單筆稽核詳情與去敏命中明細（`GET /api/v1/dlp/audits/{inspectionId}`）

呼叫 **`GET /api/v1/dlp/audits/<BLOCK_INSPECTION_ID>`**：

* **預期結果**：HTTP **`200 OK`**
  * `inspectionId`: `"<BLOCK_INSPECTION_ID>"`、`traceId`: `"p313-block-01"`、`action`: `"BLOCK"`、`findingCount`: `2`
  * `findings` 依 `startIndex ASC` 排序包含 2 筆：
    1. `sensitivityType: "TW_NATIONAL_ID"`、`detectorName: "pattern-re2j"`、`maskedSnippet: "TW_NATIONAL_ID:A12****789"`
    2. `sensitivityType: "TW_UNIFIED_BUSINESS_NO"`、`detectorName: "pattern-re2j"`、`maskedSnippet: "TW_UNIFIED_BUSINESS_NO:245**806"`
  * **零明文核對**：整份回應 JSON 內**完全不可出現** `A123456789` 或 `24536806`。

---

### 劇本三：多維度風險統計摘要（`GET /api/v1/dlp/audits/statistics`）

1. **全量統計**：呼叫 **`GET /api/v1/dlp/audits/statistics`**
   * **預期結果**（以上述 3 筆落盤事件為基準）：
     * `totalAuditCount`: `3`、`totalFindingCount`: `4`
     * `blockedCount`: `1`、`maskedCount`: `1`、`auditedCount`: `1`、`delegatedEncryptCount`: `0`
     * `countByAction`: `{"AUDIT": 1, "MASK": 1, "BLOCK": 1}`
     * `countByChannel`: `{"TEXT": 1, "API_PAYLOAD": 1, "AI_PROMPT": 1}`
     * `countBySensitivityType`: `{"TW_NATIONAL_ID": 2, "TW_UNIFIED_BUSINESS_NO": 2}`
     * `countByDetector`: `{"pattern-re2j": 4}`
2. **依管道或策略局部統計**：
   * 呼叫 **`GET /api/v1/dlp/audits/statistics?channel=AI_PROMPT&policyId=policy-default-tw`**
   * **預期結果**：`totalAuditCount: 1`、`totalFindingCount: 2`、`blockedCount: 1`。

---

### 劇本四：參數邊界與錯誤碼驗證（`400` / `404`）

| 測試項目 | 請求 | 預期 HTTP 狀態碼與錯誤碼 |
| :--- | :--- | :--- |
| 查無指定檢查 ID | `GET /api/v1/dlp/audits/insp-not-exist` | `404 Not Found` / `DLP_AUDIT_NOT_FOUND` |
| 時間起點晚於終點 | `GET /api/v1/dlp/audits?from=2026-12-31T00:00:00Z&to=2026-01-01T00:00:00Z` | `400 Bad Request` / `DLP_INVALID_ARGUMENT` |
| 每頁筆數超過上限 100 | `GET /api/v1/dlp/audits?page=0&size=101` | `400 Bad Request` / `DLP_INVALID_ARGUMENT` |
| 非法列舉值查詢參數 | `GET /api/v1/dlp/audits?action=UNKNOWN_ACTION` | `400 Bad Request` / `DLP_INVALID_PARAMETER` |

---

## 4. 一鍵 PowerShell 端對端驗收腳本

啟動本機服務（`http://localhost:8080`）後，於另一個 PowerShell 視窗直接執行：

```powershell
$base = "http://localhost:8080"
$utf8Json = "application/json; charset=utf-8"

Write-Host "=== [1] 產生測試掃描事件 (ALLOW / AUDIT / MASK / BLOCK) ===" -ForegroundColor Cyan
Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/inspections/text" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes('{"channel":"TEXT","content":"純業務會議通知","traceId":"ps-p313-allow"}')) | Out-Null
Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/inspections/text" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes('{"channel":"TEXT","content":"單據 24536806 確認","traceId":"ps-p313-audit"}')) | Out-Null
Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/inspections/text" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes('{"channel":"API_PAYLOAD","content":"編號 A123456789 登記","traceId":"ps-p313-mask"}')) | Out-Null
$blocked = Invoke-RestMethod -Method Post -Uri "$base/api/v1/dlp/inspections/text" -ContentType $utf8Json -Body ([System.Text.Encoding]::UTF8.GetBytes('{"channel":"AI_PROMPT","content":"身分證字號 A123456789 統編 24536806","traceId":"ps-p313-block"}'))
$blockedId = $blocked.inspectionId
Write-Host "Blocked inspectionId: $blockedId"

Write-Host "=== [2] 查詢分頁稽核清單 (GET /api/v1/dlp/audits) ===" -ForegroundColor Cyan
$list = Invoke-RestMethod -Method Get -Uri "$base/api/v1/dlp/audits?page=0&size=10"
Write-Host "Total audits: $($list.totalCount), page items: $($list.items.Count)"

Write-Host "=== [3] 查詢單筆詳情與去敏明細 (GET /api/v1/dlp/audits/{id}) ===" -ForegroundColor Cyan
$detail = Invoke-RestMethod -Method Get -Uri "$base/api/v1/dlp/audits/$blockedId"
$detail.findings | Format-Table sensitivityType, detectorName, confidenceScore, startIndex, endIndex, maskedSnippet -AutoSize

Write-Host "=== [4] 查詢多維度統計摘要 (GET /api/v1/dlp/audits/statistics) ===" -ForegroundColor Cyan
$stats = Invoke-RestMethod -Method Get -Uri "$base/api/v1/dlp/audits/statistics"
$stats | ConvertTo-Json -Depth 5
```

---

## 5. H2 Console 交叉核對 SQL

```sql
-- 1. 核對稽核主表與各處置動作筆數
SELECT DISPOSITION_ACTION, COUNT(*) AS AUDIT_COUNT, SUM(FINDING_COUNT) AS TOTAL_FINDINGS
FROM DLP_INSPECTION_AUDIT
GROUP BY DISPOSITION_ACTION;

-- 2. 核對各偵測器與機敏分類命中計數
SELECT DETECTOR_NAME, SENSITIVITY_TYPE, COUNT(*) AS HIT_COUNT
FROM DLP_INSPECTION_FINDING
GROUP BY DETECTOR_NAME, SENSITIVITY_TYPE
ORDER BY DETECTOR_NAME, SENSITIVITY_TYPE;
```

---

## 6. 自動化測試回歸指令

```powershell
# 1. 執行去敏稽核查詢與統計 UseCase 整合測試
.\mvnw.cmd test "-Dtest=AuditQueryUseCaseTests"

# 2. 併同驗證 REST API 端對端與 OpenAPI /v3/api-docs 路徑曝光
.\mvnw.cmd test "-Dtest=AuditQueryUseCaseTests,DlpRestApiTests"

# 3. 執行全專案 62 項測試回歸
.\mvnw.cmd clean test
```

對應測試原始碼：
* [AuditQueryUseCaseTests.java](../../src/test/java/com/dlp/application/service/AuditQueryUseCaseTests.java)
* [DlpRestApiTests.java](../../src/test/java/com/dlp/presentation/controller/DlpRestApiTests.java)

---

## 7. 驗收核對清單

- [ ] `GET /api/v1/dlp/audits` 支援 `traceId`、`policyId`、`channel`、`action`、`sensitivityType`、`from`/`to` 與分頁（`page`/`size`），且 `ALLOW` 事件不出現於清單。
- [ ] `GET /api/v1/dlp/audits/{inspectionId}` 回傳完整去敏明細（依 `startIndex` 排序），且全程零明文外洩。
- [ ] `GET /api/v1/dlp/audits/statistics` 正確聚合總事件數、總命中數、各處置動作、管道、機敏分類與偵測器計數，空區間安全回傳全 0。
- [ ] 不存在之 `inspectionId` 回傳 `404 DLP_AUDIT_NOT_FOUND`；非法時間區間／分頁回傳 `400 DLP_INVALID_ARGUMENT`；非法列舉查詢參數回傳 `400 DLP_INVALID_PARAMETER`。
- [ ] Swagger UI（`/swagger-ui.html`）與 `/v3/api-docs` 正確呈現三個 `/api/v1/dlp/audits*` 端點規格。
