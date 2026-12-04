# L1 敏感詞典（Aho-Corasick）功能測試與驗收指南

> **前置閱讀**：[本機啟動與 API 測試指南](./api-testing-guide.md) ｜ [L1 敏感詞典運作模式與維護手冊](../03-mechanism/dictionary-detection-mechanism.md)  
> **測試目標**：驗證 Aho-Corasick 敏感詞典的策略開關、兩級風險計分（`0.75` / `0.95`）、中英文不分大小寫、重疊最長匹配、與 RE2/J 結構化規則的跨引擎匯流，以及檔案上傳掃描與零明文稽核。

---

## 1. 測試前須知

1. **啟動本機服務**：
   ```powershell
   .\mvnw.cmd spring-boot:run
   ```
   * Swagger UI：`http://localhost:8080/swagger-ui.html`
   * H2 Console：`http://localhost:8080/h2-console`（JDBC URL：`jdbc:h2:mem:testdb`，Username：`sa`，Password 留空）

2. **系統內建預設詞庫**（不需改動任何設定即可測試）：
   * **一般敏感詞（分數 `0.75`）**：`僅供內部使用`、`內部機密`、`公司機密`、`INTERNAL USE ONLY`、`CONFIDENTIAL`
   * **極機密加權詞（分數 `0.95`）**：`極機密`、`最高機密`、`絕密`、`STRICTLY CONFIDENTIAL`、`TOP SECRET`

3. **重要前提（策略開關）**：
   * 系統預設策略 `policy-default-tw` 僅開啟 12 類結構化規則，**未勾選 `CUSTOM_KEYWORD`**。
   * 測試詞典命中前，須先透過「步驟一」建立一套於 `enabledTypes` 包含 `CUSTOM_KEYWORD` 的測試策略。

---

## 2. 步驟一：建立啟用敏感詞典的測試策略

呼叫 **`POST /api/v1/dlp/policies`** 建立一套同時啟用「敏感詞典」與「身分證／統編結構化規則」的測試策略（方便接續驗證單獨詞典與跨引擎匯流）：

```json
{
  "name": "dict-test-dlp",
  "description": "敏感詞典與結構化規則整合驗收策略",
  "enabled": true,
  "enabledTypes": ["CUSTOM_KEYWORD", "TW_NATIONAL_ID", "TW_UNIFIED_BUSINESS_NO"],
  "auditThreshold": 0.4,
  "maskThreshold": 0.7,
  "blockThreshold": 0.9,
  "defaultAction": "MASK",
  "maskingMode": "PARTIAL_MASK"
}
```

* **預期結果**：HTTP **`201 Created`**。請記下回應中的 `policyId`（以下範例以 `<DICT_POLICY_ID>` 代表）。

---

## 3. 六大 API 實測劇本

### 劇本一：策略未勾選 `CUSTOM_KEYWORD` 時不應誤觸（開關隔離驗證）

呼叫 **`POST /api/v1/dlp/inspections/text`**（刻意不填 `policyId`，套用未啟用詞典的預設策略 `policy-default-tw`）：

```json
{
  "channel": "TEXT",
  "content": "本文件標註極機密與僅供內部使用，不含其他個資。",
  "traceId": "dict-01-disabled-in-policy"
}
```

* **預期結果**：
  * `action`: **`"ALLOW"`**、`highestScore`: `0.0`、`findings`: `[]`
  * 確認未勾選 `CUSTOM_KEYWORD` 的策略會零耗損略過詞典引擎。

---

### 劇本二：命中一般敏感詞（`0.75` → `MASK` 部分遮罩）

呼叫 **`POST /api/v1/dlp/inspections/text`**（代入 `<DICT_POLICY_ID>`）：

```json
{
  "policyId": "<DICT_POLICY_ID>",
  "channel": "TEXT",
  "content": "本報表標註僅供內部使用，請妥善保存。",
  "traceId": "dict-02-general-mask"
}
```

* **預期結果**：
  * `action`: **`"MASK"`**、`highestScore`: **`0.75`**
  * `processedContent`: **`"本報表標註僅****用，請妥善保存。"`**（長度 6 字採部分遮罩留頭尾各 1 碼，精準驗證半開區間對齊、沒有漏遮最後一字）
  * `findings[0]`：
    * `sensitivityType`: `"CUSTOM_KEYWORD"`
    * `detectorName`: **`"dictionary-aho-corasick"`**
    * `maskedSnippet`: `"CUSTOM_KEYWORD:僅****用"`（不含原始明文）

---

### 劇本三：命中極機密加權詞與英文不分大小寫（`0.95` → `BLOCK`）

分別送出兩筆請求至 **`POST /api/v1/dlp/inspections/text`**：

**3-A 中文極機密詞**
```json
{
  "policyId": "<DICT_POLICY_ID>",
  "channel": "AI_PROMPT",
  "content": "請幫我整理這份極機密併購草案。",
  "traceId": "dict-03a-top-secret-zh"
}
```

**3-B 英文小寫機密詞（驗證 `ignoreCase()`）**
```json
{
  "policyId": "<DICT_POLICY_ID>",
  "channel": "AI_PROMPT",
  "content": "Please summarize this strictly confidential memo.",
  "traceId": "dict-03b-top-secret-en"
}
```

* **預期結果（兩筆皆相同規則）**：
  * `action`: **`"BLOCK"`**、`highestScore`: **`0.95`**、`processedContent`: **`null`**
  * 3-A `maskedSnippet`: `"CUSTOM_KEYWORD:***"`（≤ 4 字全星號）
  * 3-B `maskedSnippet`: `"CUSTOM_KEYWORD:str***************ial"`（≥ 8 字留前後各 3 碼）

---

### 劇本四：跨引擎匯流 A — 兩處全遮罩（RE2/J `0.80` + 詞典 `0.75`）

**驗證目標**：驗證兩引擎在同一流程中各自命中時，整體決策取 `max(0.80, 0.75) = 0.80 (MASK)`，且**兩處皆保留並一併遮罩**。

呼叫 **`POST /api/v1/dlp/inspections/text`**：
```json
{
  "policyId": "<DICT_POLICY_ID>",
  "channel": "API_PAYLOAD",
  "content": "本文件僅供內部使用，聯絡人 A123456789 已確認",
  "traceId": "dict-04-cross-engine-mask"
}
```

* **預期結果**：
  * `action`: **`"MASK"`**、`highestScore`: **`0.8`**
  * `processedContent`: **`"本文件僅****用，聯絡人 A12****789 已確認"`**（兩處皆完成遮罩）
  * `findings` 筆數為 **`2`**，依出現順序排列：
    1. `CUSTOM_KEYWORD` / `score = 0.75` / `detectorName = "dictionary-aho-corasick"`
    2. `TW_NATIONAL_ID` / `score = 0.8` / `detectorName = "pattern-re2j"`

---

### 劇本五：跨引擎匯流 B — 詞典高分主導阻斷（RE2/J `0.60` + 詞典 `0.95`）

**驗證目標**：驗證當 RE2/J 僅達 `AUDIT (0.60)`、詞典達 `BLOCK (0.95)` 時，整體處置擇高升級為 `BLOCK`，且明細仍**同時保留兩筆不同來源之證據**。

呼叫 **`POST /api/v1/dlp/inspections/text`**：
```json
{
  "policyId": "<DICT_POLICY_ID>",
  "channel": "TEXT",
  "content": "單據 24536806 屬極機密資料",
  "traceId": "dict-05-cross-engine-block"
}
```

* **預期結果**：
  * `action`: **`"BLOCK"`**、`highestScore`: **`0.95`**、`processedContent`: **`null`**
  * `findings` 筆數為 **`2`**（包含 `pattern-re2j` 的 `TW_UNIFIED_BUSINESS_NO:245**806` 與 `dictionary-aho-corasick` 的 `CUSTOM_KEYWORD:***`）。

---

### 劇本六：檔案上傳掃描自動聯動敏感詞典

**驗證目標**：確認 `POST /api/v1/dlp/inspections/document` 抽取檔案純文字後，同樣會觸發 Aho-Corasick 詞典掃描。

1. 在本機建立一份測試文字檔 `secret-plan.txt`，內容為：`本設計藍圖屬極機密文件，嚴禁攜出內網。`
2. 以 `curl` 上傳並指定 `<DICT_POLICY_ID>`：
   ```bash
   curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?policyId=<DICT_POLICY_ID>&traceId=dict-06-doc-block" \
     -F "file=@secret-plan.txt"
   ```
* **預期結果**：
  * HTTP **`200 OK`**
  * `detectedMimeType`: `"text/plain"`、`action`: **`"BLOCK"`**、`highestScore`: **`0.95`**、`processedContent`: **`null`**
  * `findings[0].detectorName`: `"dictionary-aho-corasick"`

---

## 4. 進階測試：自訂詞庫與重疊詞最長匹配驗證

若要測試企業專屬專案代號或「重疊詞彙最長匹配（`ignoreOverlaps()`）」，可直接透過啟動參數覆蓋 `dlp.dictionary.*`，無需修改程式碼：

```powershell
# 範例：加入企業專案代號「Project-Apollo (0.75)」與重疊詞測試（「機密 0.70」vs「最高機密 0.95」）
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--dlp.dictionary.keywords[0]=Project-Apollo --dlp.dictionary.weighted-keywords.機密=0.70 --dlp.dictionary.weighted-keywords.最高機密=0.95"
```

* 送出 `"這是 Project-Apollo 的最高機密計畫書"`：
  * `Project-Apollo` 命中 1 筆（`0.75`）。
  * `最高機密` 僅命中 **1 筆（`0.95`）**，內部的子詞 `機密` 不會重複告警。
* 若要測試全域關閉詞典引擎，可傳入 `--dlp.dictionary.enabled=false`，啟動後即使策略勾選 `CUSTOM_KEYWORD` 亦安全回傳 `ALLOW`。

---

## 5. H2 Console 零明文稽核驗證

開啟 `http://localhost:8080/h2-console` 連線至 `jdbc:h2:mem:testdb`，執行以下 SQL 驗證詞典與跨引擎命中皆已去敏落盤：

```sql
-- 1. 檢視本次詞典測試所有稽核主紀錄（劇本一 ALLOW 不應出現）
SELECT TRACE_ID, DISPOSITION_ACTION, HIGHEST_SCORE, FINDING_COUNT, DETECTED_MIME_TYPE
FROM DLP_INSPECTION_AUDIT
WHERE TRACE_ID LIKE 'dict-%'
ORDER BY INSPECTED_AT DESC;

-- 2. 檢視詞典與跨引擎明細，確認 DETECTOR_NAME 與零明文 MASKED_SNIPPET
SELECT a.TRACE_ID, f.SENSITIVITY_TYPE, f.DETECTOR_NAME, f.CONFIDENCE_SCORE, f.START_INDEX, f.END_INDEX, f.MASKED_SNIPPET
FROM DLP_INSPECTION_FINDING f
JOIN DLP_INSPECTION_AUDIT a ON f.INSPECTION_ID = a.INSPECTION_ID
WHERE a.TRACE_ID LIKE 'dict-%'
ORDER BY a.INSPECTED_AT DESC, f.START_INDEX ASC;
```

* **確認重點**：
  * `dict-01-disabled-in-policy` 不存在於稽核表（`ALLOW` 不落盤）。
  * `dict-04` 與 `dict-05` 各有 2 筆明細，分別標記 `dictionary-aho-corasick` 與 `pattern-re2j`。
  * 所有 `MASKED_SNIPPET` 欄位均不含原始未遮罩詞彙或身分證／統編明文。

---

## 6. 自動化測試指令（單元＋整合回歸）

若要在不啟動本機伺服器的情況下快速回歸驗證敏感詞典相關程式碼，可直接執行：

```powershell
# 1. 僅執行 Aho-Corasick 自動機核心單元測試（毫秒級）
.\mvnw.cmd test "-Dtest=AhoCorasickDictionaryEngineTests"

# 2. 執行涵蓋詞典的文字掃描與檔案掃描整合測試
.\mvnw.cmd test "-Dtest=AhoCorasickDictionaryEngineTests,InspectTextUseCaseTests,InspectDocumentUseCaseTests"
```

對應測試原始碼：
* [AhoCorasickDictionaryEngineTests.java](../../src/test/java/com/dlp/infrastructure/engine/detection/dictionary/AhoCorasickDictionaryEngineTests.java)
* [InspectTextUseCaseTests.java](../../src/test/java/com/dlp/application/service/InspectTextUseCaseTests.java)
* [InspectDocumentUseCaseTests.java](../../src/test/java/com/dlp/application/service/InspectDocumentUseCaseTests.java)

---

## 7. 驗收核對清單

- [ ] 未勾選 `CUSTOM_KEYWORD` 的預設策略送入 `"極機密"` 回傳 `ALLOW`，不誤觸詞典。
- [ ] 一般詞（`僅供內部使用`）分數 `0.75` 觸發 `MASK`，遮罩位置精準對齊（`僅****用`）。
- [ ] 極機密詞（`極機密`、`strictly confidential`）分數 `0.95` 觸發 `BLOCK`，英文大小寫無感且回傳 `processedContent = null`。
- [ ] RE2/J 與詞典同時命中時，整體處置取最高分，且 `findings`、遮罩與 H2 稽核表皆保留全部達標命中。
- [ ] 上傳內含詞典關鍵字的檔案至 `/api/v1/dlp/inspections/document` 可正確攔截並標記真實 MIME。
- [ ] H2 稽核明細 `MASKED_SNIPPET` 查無任何原始敏感明文。
