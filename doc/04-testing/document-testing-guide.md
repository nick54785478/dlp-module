# 檔案 DLP 掃描（Apache Tika + 安全防護）功能測試與驗收指南

> **前置閱讀**：[本機啟動與 API 測試指南](./api-testing-guide.md) ｜ [測試範本總覽（11 份現成檔案）](./templates/README.md) ｜ [敏感詞典專項測試指南](./dictionary-testing-guide.md)  
> **測試目標**：驗證 `POST /api/v1/dlp/inspections/document` 對 TXT、CSV、HTML、PDF、ZIP 等多格式文件的 Magic Bytes 真實 MIME 辨識、假副檔名繞過識破、四段風險處置、檔案安全邊界防護（空檔／超大檔／深層巢狀／ZIP Bomb）與零明文稽核落盤。

---

## 1. 測試前須知與預設安全上限

1. **啟動本機服務**：
   ```powershell
   .\mvnw.cmd spring-boot:run
   ```
   * Swagger UI：`http://localhost:8080/swagger-ui.html`（端點：`POST /api/v1/dlp/inspections/document`）
   * H2 Console：`http://localhost:8080/h2-console`（JDBC URL：`jdbc:h2:mem:testdb`，Username：`sa`，Password 留空）

2. **內建檔案擷取安全邊界預設值**（`application.yml` → `dlp.extraction.*`）：

| 安全參數 | 預設上限 | 觸發後回傳 HTTP / 錯誤碼 |
| :--- | :---: | :--- |
| `max-file-size-bytes`（單檔最大體積） | `10 MB` (`10485760`) | `413` / `DLP_FILE_TOO_LARGE` |
| `max-extracted-chars`（單次最多抽字） | `200,000` 字元 | 自動截斷並安全續掃（`truncated=true`） |
| `max-archive-depth`（ZIP 巢狀深度） | `3` 層 | `422` / `DLP_MAX_NESTING_DEPTH_EXCEEDED` |
| `max-archive-entries`（ZIP 總條目數） | `100` 筆 | `422` / `DLP_MAX_ARCHIVE_ENTRIES_EXCEEDED` |
| `max-uncompressed-archive-bytes` | `50 MB` (`52428800`) | `422` / `DLP_ZIP_BOMB_DETECTED` |
| `max-compression-ratio`（膨脹倍率） | `100.0` 倍 | `422` / `DLP_ZIP_BOMB_DETECTED` |

3. **開箱即用範本檔案**：以下所有劇本均直接對應 [doc/04-testing/templates/](./templates/README.md) 內的 11 份無害模擬範本檔，無需手動建立測試檔。

---

## 2. 七大檔案 DLP 實測劇本

### 劇本一：正常文件放行（`ALLOW`，不產生稽核紀錄）

* **使用範本**：[01-clean-meeting-notes.txt](./templates/01-clean-meeting-notes.txt)
* **測試指令**：
  ```bash
  curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=doc-01-allow" \
    -F "file=@doc/04-testing/templates/01-clean-meeting-notes.txt"
  ```
* **預期結果**：
  * HTTP `200 OK`
  * `detectedMimeType`: `"text/plain"`、`action`: **`"ALLOW"`**、`highestScore`: `0.0`、`findings`: `[]`
  * H2 稽核表**不新增**此筆紀錄。

---

### 劇本二：四段門檻完整驗證（`AUDIT` / `MASK` / `BLOCK` + HTML／CSV 抽字）

依序以預設策略（`policy-default-tw`：`0.40 / 0.70 / 0.90`，`PARTIAL_MASK`）上傳三份範本：

1. **僅稽核不遮罩（`AUDIT`）** — [02-audit-ubn-only.txt](./templates/02-audit-ubn-only.txt)
   ```bash
   curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=doc-02-audit" \
     -F "file=@doc/04-testing/templates/02-audit-ubn-only.txt"
   ```
   * **預期結果**：`detectedMimeType`: `"text/plain"`、`action`: **`"AUDIT"`**、`highestScore`: **`0.6`**、`processedContent` 保留原文不變。

2. **CSV 表格多筆部分遮罩（`MASK`）** — [03-mask-pii-no-context.csv](./templates/03-mask-pii-no-context.csv)
   ```bash
   curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=doc-03-mask-csv" \
     -F "file=@doc/04-testing/templates/03-mask-pii-no-context.csv"
   ```
   * **預期結果**：`action`: **`"MASK"`**、`highestScore`: **`0.8`**、`processedContent` 中兩筆身分證、手機與 Email 全部完成部分遮罩（如 `A12****789`、`B22****782`），且 `findings` 不含任何明文。

3. **HTML 網頁去標籤抽字＋上下文阻斷（`BLOCK`）** — [04-block-pii-with-context.html](./templates/04-block-pii-with-context.html)
   ```bash
   curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=doc-04-block-html" \
     -F "file=@doc/04-testing/templates/04-block-pii-with-context.html"
   ```
   * **預期結果**：`detectedMimeType`: **`"text/html"`**、`action`: **`"BLOCK"`**、`highestScore`: **`1.0`**、`processedContent`: **`null`**。

---

### 劇本三：真實 PDF 文件內容擷取與阻斷（Apache Tika + PDFBox）

* **使用範本**：[11-sample-report.pdf](./templates/11-sample-report.pdf)（標準 PDF 1.4，內含 National ID、Tax ID 與 Credit Card）
* **測試指令**：
  ```bash
  curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=doc-05-block-pdf" \
    -F "file=@doc/04-testing/templates/11-sample-report.pdf"
  ```
* **預期結果**：
  * HTTP `200 OK`
  * `detectedMimeType`: **`"application/pdf"`**、`action`: **`"BLOCK"`**、`highestScore`: **`1.0`**、`processedContent`: **`null`**
  * `findings` 涵蓋 `TW_NATIONAL_ID`、`TW_UNIFIED_BUSINESS_NO`、`CREDIT_CARD` 共 3 筆去敏明細。

---

### 劇本四：檔案防誤報零雜訊驗證

* **使用範本**：[05-false-positive-dummy.txt](./templates/05-false-positive-dummy.txt)（含非法檢核碼身分證／統編／Luhn 假卡號／公網 IP／低熵假金鑰）
* **測試指令**：
  ```bash
  curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=doc-06-false-positive" \
    -F "file=@doc/04-testing/templates/05-false-positive-dummy.txt"
  ```
* **預期結果**：HTTP `200 OK`、`action`: **`"ALLOW"`**、`highestScore`: `0.0`、`findings`: `[]`（全數假資料於第二段校驗淘汰）。

---

### 劇本五：ZIP 壓縮檔遞迴抽字與「假副檔名繞過」識破

1. **合法多檔案 ZIP 壓縮檔（`MASK`）** — [07-valid-archive.zip](./templates/07-valid-archive.zip)
   ```bash
   curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=doc-07-valid-zip" \
     -F "file=@doc/04-testing/templates/07-valid-archive.zip"
   ```
   * **預期結果**：`detectedMimeType`: **`"application/zip"`**、`action`: **`"MASK"`**、`highestScore`: **`0.8`**、壓縮檔內 `reports/staff.txt` 的身分證完成部分遮罩。

2. **偽裝成 `.jpg` 的 ZIP 壓縮檔（假副檔名識破 → `BLOCK`）** — [08-fake-extension-zip.jpg](./templates/08-fake-extension-zip.jpg)
   ```bash
   curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=doc-08-fake-ext" \
     -F "file=@doc/04-testing/templates/08-fake-extension-zip.jpg"
   ```
   * **預期結果**：
     * `fileName`: `"08-fake-extension-zip.jpg"`
     * `detectedMimeType`: **`"application/zip"`**（依 Magic Bytes 識破，**絕不被 `.jpg` 誤導為 `image/jpeg`**）
     * `action`: **`"BLOCK"`**、`highestScore`: **`1.0`**、`processedContent`: **`null`**

---

### 劇本六：安全邊界與惡意壓縮檔防護（`400` / `413` / `422`）

1. **壓縮檔超過最大巢狀遞迴深度（4 層 > 預設 3 層）** — [09-deep-nested-archive.zip](./templates/09-deep-nested-archive.zip)
   ```bash
   curl -i -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=doc-09-deep-zip" \
     -F "file=@doc/04-testing/templates/09-deep-nested-archive.zip"
   ```
   * **預期結果**：HTTP **`422`**，`errorCode`: **`"DLP_MAX_NESTING_DEPTH_EXCEEDED"`**。

2. **模擬 ZIP Bomb 高膨脹比率攔截（434 bytes → 300 KB，膨脹比 > 500x）** — [10-simulated-zip-bomb.zip](./templates/10-simulated-zip-bomb.zip)
   ```bash
   curl -i -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=doc-10-zip-bomb" \
     -F "file=@doc/04-testing/templates/10-simulated-zip-bomb.zip"
   ```
   * **預期結果**：HTTP **`422`**，`errorCode`: **`"DLP_ZIP_BOMB_DETECTED"`**（對本機安全無害，解壓流即時中斷不佔記憶體）。

3. **空檔案上傳防護**
   ```powershell
   New-Item -ItemType File -Force -Path "$env:TEMP\empty.txt" | Out-Null
   curl.exe -i -X POST "http://localhost:8080/api/v1/dlp/inspections/document" -F "file=@$env:TEMP\empty.txt"
   ```
   * **預期結果**：HTTP **`400 Bad Request`**，`errorCode`: **`"DLP_EMPTY_DOCUMENT"`**。

4. **單檔體積超限驗證（不需建立 10 MB 大檔的快速測法）**
   * 以小上限參數重啟服務：
     ```powershell
     .\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--dlp.extraction.max-file-size-bytes=100"
     ```
   * 上傳任一超過 100 bytes 的範本（例如 `01-clean-meeting-notes.txt`）→ 預期 HTTP **`413`**，`errorCode`: **`"DLP_FILE_TOO_LARGE"`**。

---

### 劇本七：檔案掃描切換不同策略與聯動敏感詞典

* **使用範本**：[06-dictionary-keywords.txt](./templates/06-dictionary-keywords.txt)
* **比較三種策略結果**：
  1. **預設策略（`policy-default-tw`，未啟用詞典）**：不帶 `policyId` 上傳 → **`AUDIT`**（`0.60`，僅命中統編）。
  2. **AI 嚴格策略（`policy-ai-strict`）**：加上 `?policyId=policy-ai-strict` → **`MASK`**（`0.60`，門檻 `0.50` 且採 `FULL_REDACT` 全遮蔽為 `[REDACTED]`）。
  3. **啟用詞典策略（依 [敏感詞典專項測試指南](./dictionary-testing-guide.md) 建立之 `dict-test-dlp`）**：加上 `?policyId=<DICT_POLICY_ID>` → 由詞典「極機密」主導升級為 **`BLOCK`**（`0.95`），且明細同時保留 `pattern-re2j` 與 `dictionary-aho-corasick`。

---

## 3. PowerShell 一鍵批次抽測腳本（11 份範本）

服務啟動後，直接於專案根目錄執行下列 PowerShell 指令，即可一次跑完 11 份範本並檢視 HTTP 狀態碼、真實 MIME 與處置結果：

```powershell
$files = Get-ChildItem -Path "doc\04-testing\templates" -File | Where-Object { $_.Name -ne "README.md" } | Sort-Object Name
foreach ($f in $files) {
    Write-Host "`n=== $($f.Name) ===" -ForegroundColor Cyan
    curl.exe -s -w "`nHTTP_STATUS: %{http_code}`n" -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=batch-$($f.BaseName)" -F "file=@$($f.FullName)"
}
```

---

## 4. H2 Console 檔案掃描稽核驗證 SQL

開啟 `http://localhost:8080/h2-console` 連線至 `jdbc:h2:mem:testdb`，執行以下 SQL 驗證所有非放行檔案事件皆紀錄了**真實偵測 MIME 類型**且**零明文落盤**：

```sql
-- 1. 檢視檔案通道稽核主檔（確認 application/pdf、application/zip、text/html 正確落盤）
SELECT TRACE_ID, CHANNEL, DETECTED_MIME_TYPE, DISPOSITION_ACTION, HIGHEST_SCORE, FINDING_COUNT
FROM DLP_INSPECTION_AUDIT
WHERE CHANNEL = 'DOCUMENT'
ORDER BY INSPECTED_AT DESC;

-- 2. 檢視對應去敏明細，確認無任何原始明文外洩
SELECT a.TRACE_ID, a.DETECTED_MIME_TYPE, f.SENSITIVITY_TYPE, f.DETECTOR_NAME, f.CONFIDENCE_SCORE, f.MASKED_SNIPPET
FROM DLP_INSPECTION_FINDING f
JOIN DLP_INSPECTION_AUDIT a ON f.INSPECTION_ID = a.INSPECTION_ID
WHERE a.CHANNEL = 'DOCUMENT'
ORDER BY a.INSPECTED_AT DESC, f.START_INDEX ASC;
```

---

## 5. 自動化測試回歸指令

無需啟動本機伺服器即可執行完整檔案 DLP 單元、UseCase 整合與 MockMvc API 自動化回歸測試（含對 11 份範本檔的端對端驗證）：

```powershell
# 執行檔案擷取安全引擎、文件掃描 UseCase（含 11 份範本驗證）與 REST API 測試
.\mvnw.cmd test "-Dtest=TikaContentExtractionEngineTests,InspectDocumentUseCaseTests,DlpRestApiTests"
```

對應測試原始碼：
* [TikaContentExtractionEngineTests.java](../../src/test/java/com/dlp/infrastructure/engine/extraction/TikaContentExtractionEngineTests.java)
* [InspectDocumentUseCaseTests.java](../../src/test/java/com/dlp/application/service/InspectDocumentUseCaseTests.java)
* [DlpRestApiTests.java](../../src/test/java/com/dlp/presentation/controller/DlpRestApiTests.java)

---

## 6. 驗收核對清單

- [ ] `01-clean-meeting-notes.txt` 與 `05-false-positive-dummy.txt` 回傳 `ALLOW` 且 H2 不產生稽核紀錄。
- [ ] `02`（`AUDIT`）、`03`（`MASK`）、`04`（HTML `BLOCK`）、`11`（PDF `BLOCK`）皆精準辨識真實 MIME 並執行對應處置。
- [ ] `07-valid-archive.zip` 正確展開抽字並遮罩；`08-fake-extension-zip.jpg` 依 Magic Bytes 識破為 `application/zip` 並阻斷。
- [ ] 空檔案回傳 `400`、超限大檔回傳 `413`、`09-deep-nested-archive.zip` 與 `10-simulated-zip-bomb.zip` 回傳 `422` 對應錯誤碼。
- [ ] `06-dictionary-keywords.txt` 在切換預設策略與啟用 `CUSTOM_KEYWORD` 策略時正確由 `AUDIT` 升級為 `BLOCK`。
- [ ] H2 `DLP_INSPECTION_AUDIT` 紀錄真實 `DETECTED_MIME_TYPE`，且 `DLP_INSPECTION_FINDING` 查無任何原始敏感明文。
