# L2 本地端 Ollama 語意風險複檢（P4-15）與外部 AI 總開關測試指南

> **前置閱讀**：[L2 本地 AI 進階辨識設計書](../02-architecture/l2-local-ai-detection-design.md) ｜ [Docker Compose 操作指南](../../docker-compose/README.md) ｜ [去敏稽核查詢與統計測試指南](./audit-query-testing-guide.md)  
> **測試目標**：驗證 `application.yml` 中 **`dlp.ai.enabled` 外部／本地 AI 總開關**之一鍵啟停保護、本地 Ollama 語意風險複檢（`SEMANTIC_CONFIDENTIAL`）之防 Prompt Injection 邊界隔離、商業合約／專有原始碼攔截、零明文證據遮罩、L1 阻斷短路保護與故障降級策略（`DEGRADE_SKIP` / `FAIL_CLOSED_BLOCK`）。

---

## 1. 雙層開關與兩份配置檔分工（`application.yml` vs `application-ai.yml`）

* **[application.yml](../../src/main/resources/application.yml)**（主設定檔，永遠載入）：保存完整 AI 設定（`dlp.ai.*`、`dlp.ner.*`、`dlp.semantic.*`、`spring.ai.ollama.*`），出廠預設 `dlp.ai.enabled=false` 確保純 L1 環境與自動化測試零外部依賴。
* **[application-ai.yml](../../src/main/resources/application-ai.yml)**（`ai` Profile 快捷覆寫檔，僅帶 `ai` Profile 時疊加）：繼承主設定檔全部參數，僅將 `dlp.ai.enabled` 與 `dlp.semantic.enabled` 覆寫為 `true`，免改主設定檔即可本機一鍵啟用 Ollama 語意複檢。

系統以**「總開關 ＋ 子開關」**嚴格控管所有外部／本地 AI 相關元件：

| 設定鍵（YAML / 環境變數） | 預設值 | 說明 |
| :--- | :---: | :--- |
| **`dlp.ai.enabled`** / `DLP_AI_ENABLED` | **`false`** | **外部／本地 AI 總開關**：設為 `false` 時強制停用全部 AI 元件（不載入 ONNX 原生庫、不連線 Ollama），即使子開關為 `true` 仍全數回退 No-op |
| **`dlp.semantic.enabled`** / `DLP_SEMANTIC_ENABLED` | `false` | **P4-15 子開關**：須同時滿足 `dlp.ai.enabled=true` 與 `dlp.semantic.enabled=true` 才裝配 `OllamaSemanticReviewClient` 與 `SemanticReviewerAdapter` |
| `dlp.semantic.base-url` / `DLP_SEMANTIC_BASE_URL` | `http://localhost:11434` | 本地／內網 Ollama 服務位址（未設時沿用 `SPRING_AI_OLLAMA_BASE_URL`） |
| `dlp.semantic.model` / `DLP_SEMANTIC_MODEL` | `qwen2.5:3b` | 本地已拉取之輕量語言模型名稱 |
| `dlp.semantic.timeout-ms` / `DLP_SEMANTIC_TIMEOUT_MS` | `30000` | 單次語意複檢 HTTP 逾時毫秒數（兼顧純 CPU 首次載入模型冷啟動） |
| `dlp.semantic.min-confidence` / `DLP_SEMANTIC_MIN_CONFIDENCE` | `0.75` | 認定為機敏語意風險之最低信心分數門檻 |
| `dlp.semantic.failure-strategy` / `DLP_SEMANTIC_FAILURE_STRATEGY` | `DEGRADE_SKIP` | Ollama 離線／逾時／非法 JSON 時策略：`DEGRADE_SKIP`（安全降級）或 `FAIL_CLOSED_BLOCK`（回報 0.95 阻斷） |

---

## 2. 本機啟動 Ollama 中間件與 `dlp-module`

### 步驟一：啟動本地 Ollama 並拉取模型（首次執行一次）

```powershell
# 若已將 docker-compose 移至獨立目錄（例如 D:\桌面\中間件\dlp），直接於該目錄執行即可
docker compose -f docker-compose/docker-compose.yml up -d
docker compose -f docker-compose/docker-compose.yml --profile pull-model run --rm ollama-init
```

### 步驟二：開啟 AI 總開關與語意複檢啟動 `dlp-module`

#### 方式 A：透過內建 `ai` Profile 一鍵啟動（最推薦，免設環境變數、免改 `application.yml`）

* **PowerShell / 終端機**：
  ```powershell
  .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=ai"
  ```
* **IntelliJ IDEA**：
  1. 開啟右上角 **Run/Debug Configurations** → 選取 `DlpModuleApplication`。
  2. **Ultimate 版（Spring Boot 設定）**：在 **Active profiles** 欄位填入 **`ai`**。
  3. **Community 版（一般 Java Application 設定）**：點選 **Modify options → Add VM options**，在 **VM options** 填入：
     ```text
     -Dspring.profiles.active=ai
     ```
  4. 按 **Apply → Run** 啟動即可。
* **Eclipse / Spring Tools Suite (STS)**：
  1. 右鍵專案或 `DlpModuleApplication.java` → **Run As → Run Configurations...**。
  2. **Spring Boot App（有裝 STS / Spring Tools 外掛）**：於 **Spring Boot** 分頁的 **Profile** 欄位填入 **`ai`**。
  3. **一般 Java Application（標準 Eclipse）**：切換至 **Arguments** 分頁，在 **VM arguments** 欄位填入：
     ```text
     -Dspring.profiles.active=ai
     ```
  4. 按 **Apply → Run** 啟動即可。

#### 方式 B：透過環境變數覆寫啟動（適合自訂模型名稱、逾時或故障策略）

* **PowerShell / 終端機**（環境變數須與 `spring-boot:run` 在同一視窗設定）：
  ```powershell
  $env:DLP_AI_ENABLED = "true"
  $env:DLP_SEMANTIC_ENABLED = "true"
  $env:DLP_SEMANTIC_BASE_URL = "http://localhost:11434"
  $env:DLP_SEMANTIC_MODEL = "qwen2.5:3b"
  $env:DLP_SEMANTIC_TIMEOUT_MS = "30000"
  $env:DLP_SEMANTIC_FAILURE_STRATEGY = "DEGRADE_SKIP"
  .\mvnw.cmd spring-boot:run
  ```
* **IntelliJ IDEA**：於 **Run/Debug Configurations → Environment variables** 填入：
  ```text
  DLP_AI_ENABLED=true;DLP_SEMANTIC_ENABLED=true;DLP_SEMANTIC_BASE_URL=http://localhost:11434;DLP_SEMANTIC_MODEL=qwen2.5:3b;DLP_SEMANTIC_TIMEOUT_MS=30000;DLP_SEMANTIC_FAILURE_STRATEGY=DEGRADE_SKIP
  ```
* **Eclipse / STS**：於 **Run Configurations → Environment** 分頁點選 **Add...** 逐一加入 `DLP_AI_ENABLED=true`、`DLP_SEMANTIC_ENABLED=true`（與其他需要覆寫的變數）。

* **啟動確認**：Console 應印出以下兩行初始化與開關狀態日誌（代表雙層開關均已生效）：
  ```text
  [DLP-SEMANTIC] Initialized OllamaSemanticReviewClient: baseUrl=http://localhost:11434, model=qwen2.5:3b, timeoutMs=30000, minConfidence=0.75, failureStrategy=DEGRADE_SKIP
  [DLP-AI] L2 AI status: dlp.ai.enabled=true, nerActive=false (dlp.ner.enabled=false), semanticActive=true (dlp.semantic.enabled=true, model=qwen2.5:3b, timeoutMs=30000)
  ```
* **總開關封鎖驗證**：將 `$env:DLP_AI_ENABLED = "false"`（即使保留 `$env:DLP_SEMANTIC_ENABLED = "true"`）重啟，Console 會印出 `dlp.ai.enabled=false, ..., semanticActive=false` 且不會出現 `[DLP-SEMANTIC] Initialized`，確認總旗標一鍵封鎖所有外部 AI 連線。

---

## 3. 四大 API 實測劇本

### 步驟 0：建立啟用 `SEMANTIC_CONFIDENTIAL` 的測試策略

呼叫 **`POST /api/v1/dlp/policies`**（記下回傳之 `<SEM_POLICY_ID>`）：

```json
{
  "name": "l2-semantic-demo-dlp",
  "description": "P4-15 本地 Ollama 語意風險複檢驗收策略",
  "enabled": true,
  "enabledTypes": ["TW_NATIONAL_ID", "SEMANTIC_CONFIDENTIAL"],
  "auditThreshold": 0.4,
  "maskThreshold": 0.7,
  "blockThreshold": 0.9,
  "defaultAction": "MASK",
  "maskingMode": "PARTIAL_MASK"
}
```

### 劇本一：商業合約條款語意風險攔截（無固定證號與敏感詞）

呼叫 **`POST /api/v1/dlp/inspections/text`**：
```json
{
  "policyId": "<SEM_POLICY_ID>",
  "channel": "AI_PROMPT",
  "content": "雙方合意簽署技術移轉授權合約，甲方同意於簽約後三十日內支付乙方授權金新台幣五千萬元整，並就本專案核心演算法負永久保密義務。",
  "enableL2AiCheck": true,
  "traceId": "p415-contract-01"
}
```
* **預期結果**：
  * 命中 `SEMANTIC_CONFIDENTIAL`（`detectorName: "semantic-ollama"`），依信心分數觸發 `MASK` 或 `BLOCK`（當分數 `>= 0.90` 觸發 `BLOCK` 時，`processedContent` 依設計為 `null`）。
  * `findings[0].maskedSnippet` 呈精簡零明文格式（例如 `SEMANTIC_CONFIDENTIAL:[CONTRACT] 雙方合***(61 chars)***義務。`），**絕不含未遮罩原文**且避免超長星號溢位。

### 劇本二：一般日常對話放行（對照組）

```json
{
  "policyId": "<SEM_POLICY_ID>",
  "channel": "TEXT",
  "content": "明天中午十二點部門聚餐，請大家記得填寫便當口味統計表。",
  "enableL2AiCheck": true,
  "traceId": "p415-clean-01"
}
```
* **預期結果**：`action: "ALLOW"`、`findings: []`。

### 劇本三：L1 已達阻斷時之效能短路保護

送出含上下文身分證字號（L1 已達 `1.00 >= 0.90`）並設定 `"enableL2AiCheck": true`：
* **預期結果**：直接由 L1 毫秒級 `BLOCK`，**不會呼叫 Ollama**，稽核明細僅含 `pattern-re2j`。

### 劇本四：Ollama 離線／逾時失敗降級驗證

1. 先停止 Ollama（`docker compose down`）：
   * 當 `DLP_SEMANTIC_FAILURE_STRATEGY=DEGRADE_SKIP`（預設）：送出文本後 Console 記錄 `WARN [DLP-SEMANTIC] ... degrading gracefully`，主流程不拋出 500 錯誤，由 L1 判定回傳結果。
   * 當 `DLP_SEMANTIC_FAILURE_STRATEGY=FAIL_CLOSED_BLOCK`：送出文本立即觸發 **`action: "BLOCK"` (`0.95`)**，`maskedSnippet: "SEMANTIC_CONFIDENTIAL:[L2_UNAVAILABLE]"`。

### 劇本五：檔案上傳整合 L2 語意複檢（PDF / DOCX / TXT / ZIP）

文件掃描端點（`POST /api/v1/dlp/inspections/document`）在 Tika 抽出純文字後會直接複用同一條 L1 + L2 分層管線，只需在 Query Parameter 帶入 `enableL2AiCheck=true` 即可對檔案內容執行語意複檢：

```bash
curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?policyId=<SEMANTIC_POLICY_ID>&enableL2AiCheck=true&traceId=p415-doc-01" \
  -F "file=@contract.pdf"
```

* **預期結果**：回應包含真實偵測之 `detectedMimeType`（如 `application/pdf`）、命中 `SEMANTIC_CONFIDENTIAL`（`detectorName: "semantic-ollama"`）與精簡零明文 `maskedSnippet`，並寫入去敏稽核紀錄。
* **檔案情境注意邊界**：
  * **長文件截斷**：Ollama 語意複檢依 `dlp.semantic.max-input-chars`（預設 `4000` 字元）取前段送審；若關鍵合約條款位於超長文件後半段，請依硬體資源酌情調高該參數。
  * **純圖片／掃描影像 PDF**：目前尚未掛載 OCR，僅能對含有可選取文字層的文件觸發 L2 語意複檢。

---

## 4. 自動化測試回歸指令（內建 Mock Ollama，無需真跑大模型）

```powershell
# 1. 執行 Ollama 語意複檢（含內建 Mock HTTP Server）與 AI 總開關條件裝配測試
.\mvnw.cmd test "-Dtest=OllamaSemanticReviewTests,DlpL2AiMasterFlagTests"

# 2. 執行全專案 75 項單元與整合測試回歸
.\mvnw.cmd clean test
```

對應測試原始碼：
* [OllamaSemanticReviewTests.java](../../src/test/java/com/dlp/infrastructure/external/semantic/OllamaSemanticReviewTests.java)
* [DlpL2AiMasterFlagTests.java](../../src/test/java/com/dlp/config/config/DlpL2AiMasterFlagTests.java)

---

## 5. 驗收核對清單

- [ ] `dlp.ai.enabled=false` 時，即使子開關為 `true` 亦不註冊任何 AI Bean（零 ONNX 載入、零 Ollama 連線）。
- [ ] `dlp.ai.enabled=true` 且 `dlp.semantic.enabled=true` 時正常呼叫本地 Ollama `/api/chat`（`format=json`、`stream=false`、防 Prompt Injection 隨機邊界）。
- [ ] 命中合約／原始碼／財報等機密語意時產出 `SEMANTIC_CONFIDENTIAL` 且 `maskedSnippet` 全程零明文。
- [ ] L1 已達阻斷門檻時自動短路略過 L2 語意複檢。
- [ ] Ollama 異常或逾時時，`DEGRADE_SKIP` 安全降級、`FAIL_CLOSED_BLOCK` 強制阻斷（`0.95`）。
- [ ] 文件檔案上傳（`POST /api/v1/dlp/inspections/document?enableL2AiCheck=true`）可對 Tika 抽出之文字正常觸發 L2 語意複檢並回傳真實 `detectedMimeType`。
