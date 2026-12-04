# 檔案 DLP 測試範本總覽（`doc/04-testing/templates/`）

本目錄收錄 **11 份可直接上傳測試的檔案範本**（全數使用無害模擬測試編號，不含任何真實個資），供開發者與 QA 直接透過 Swagger UI（`http://localhost:8080/swagger-ui.html` → `POST /api/v1/dlp/inspections/document`）或 `curl` 驗證檔案 DLP 完整能力。

---

## 範本檔案與預期結果對照表

> 預設欄位「預期結果」以系統預設策略 `policy-default-tw`（門檻 `0.40 / 0.70 / 0.90`，`PARTIAL_MASK`）為基準。

| 編號 | 檔案名稱 | 檔案類型 / 構造說明 | 真實偵測 MIME (`detectedMimeType`) | 預期處置 / HTTP 結果 | 驗證重點 |
| :---: | :--- | :--- | :---: | :--- | :--- |
| **01** | [01-clean-meeting-notes.txt](./01-clean-meeting-notes.txt) | 無機敏內容之會議紀錄純文字 | `text/plain` | `200` → **`ALLOW`** (`0.0`) | 正常檔案放行、不產生稽核紀錄 |
| **02** | [02-audit-ubn-only.txt](./02-audit-ubn-only.txt) | 無上下文合法統編 `24536806` + 內網 IP `10.20.30.40` | `text/plain` | `200` → **`AUDIT`** (`0.60`) | 中低風險僅落稽核、原文不改動 |
| **03** | [03-mask-pii-no-context.csv](./03-mask-pii-no-context.csv) | CSV 表格含無上下文身分證、手機與 Email | `text/plain` | `200` → **`MASK`** (`0.80`) | 多筆命中一併部分遮罩、零明文稽核 |
| **04** | [04-block-pii-with-context.html](./04-block-pii-with-context.html) | HTML 網頁含「身分證字號」「信用卡卡號」「統一編號」 | `text/html` | `200` → **`BLOCK`** (`1.00`) | Tika 剝除 HTML 標籤抽字＋高風險上下文阻斷 |
| **05** | [05-false-positive-dummy.txt](./05-false-positive-dummy.txt) | 假身分證、假統編、假卡號、公網 IP、低熵假金鑰 | `text/plain` | `200` → **`ALLOW`** (`0.0`) | 驗證第二段演算法校驗與資訊熵零誤報 |
| **06** | [06-dictionary-keywords.txt](./06-dictionary-keywords.txt) | 含「僅供內部使用」「極機密」「strictly confidential」＋無上下文統編 | `text/plain` | 預設策略：`AUDIT` (`0.60`)<br>啟用 `CUSTOM_KEYWORD` 策略：**`BLOCK`** (`0.95`) | 驗證 Aho-Corasick 敏感詞典開關與跨引擎匯流 |
| **07** | [07-valid-archive.zip](./07-valid-archive.zip) | 合法 ZIP（內含安全摘要＋含無上下文身分證之文字檔） | `application/zip` | `200` → **`MASK`** (`0.80`) | 驗證壓縮檔多條目展開抽字與遮罩 |
| **08** | [08-fake-extension-zip.jpg](./08-fake-extension-zip.jpg) | **偽裝為 `.jpg` 的 ZIP 壓縮檔**（內含身分證字號） | **`application/zip`** | `200` → **`BLOCK`** (`1.00`) | 驗證 Magic Bytes 識破假副檔名繞過 |
| **09** | [09-deep-nested-archive.zip](./09-deep-nested-archive.zip) | **4 層巢狀 ZIP**（超過預設 `maxArchiveDepth = 3`） | — | **`422`** (`DLP_MAX_NESTING_DEPTH_EXCEEDED`) | 驗證壓縮檔巢狀遞迴深度防護 |
| **10** | [10-simulated-zip-bomb.zip](./10-simulated-zip-bomb.zip) | **無害模擬 ZIP Bomb**（434 bytes 壓縮 300 KB 零字元，膨脹比 > 500x） | — | **`422`** (`DLP_ZIP_BOMB_DETECTED`) | 驗證高壓縮膨脹比率即時攔截 |
| **11** | [11-sample-report.pdf](./11-sample-report.pdf) | **標準 PDF 1.4 報表**（含 National ID、Tax ID、Credit Card） | **`application/pdf`** | `200` → **`BLOCK`** (`1.00`) | 驗證 Apache Tika + PDFBox 真實 PDF 抽取與阻斷 |

---

## 快速測試指令

### 1. 使用 Swagger UI 互動測試（最推薦）
1. 啟動服務：`.\mvnw.cmd spring-boot:run`
2. 瀏覽器開啟 `http://localhost:8080/swagger-ui.html`
3. 展開 **DLP 掃描檢查** → **`POST /api/v1/dlp/inspections/document`** → 點選 **Try it out** → 選擇本目錄下任一範本檔即可即時檢視 `detectedMimeType`、`action`、`highestScore`、`findings` 與錯誤碼。

### 2. 使用 `curl` 批次抽測範例

```bash
# 01 正常放行 (ALLOW)
curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=tpl-01" \
  -F "file=@doc/04-testing/templates/01-clean-meeting-notes.txt"

# 03 CSV 表格部分遮罩 (MASK, 0.80)
curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=tpl-03" \
  -F "file=@doc/04-testing/templates/03-mask-pii-no-context.csv"

# 08 假副檔名 .jpg 實為 ZIP (detectedMimeType=application/zip, BLOCK)
curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=tpl-08" \
  -F "file=@doc/04-testing/templates/08-fake-extension-zip.jpg"

# 10 模擬 ZIP Bomb (HTTP 422 DLP_ZIP_BOMB_DETECTED)
curl -i -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=tpl-10" \
  -F "file=@doc/04-testing/templates/10-simulated-zip-bomb.zip"

# 11 真實 PDF 抽取與阻斷 (detectedMimeType=application/pdf, BLOCK)
curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?traceId=tpl-11" \
  -F "file=@doc/04-testing/templates/11-sample-report.pdf"
```

> 測試 `06-dictionary-keywords.txt` 的詞典攔截情境時，請先依 [敏感詞典專項測試指南](../dictionary-testing-guide.md) 建立啟用 `CUSTOM_KEYWORD` 的策略，並於查詢參數加上 `?policyId=<策略ID>`。
