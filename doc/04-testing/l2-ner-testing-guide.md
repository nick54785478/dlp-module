# L2 本地端 ONNX NER 實體辨識（P4-14）功能測試與驗收指南

> **前置閱讀**：[本機啟動與 API 測試指南](./api-testing-guide.md) ｜ [L2 本地 AI 進階辨識設計書](../02-architecture/l2-local-ai-detection-design.md) ｜ [去敏稽核查詢與統計測試指南](./audit-query-testing-guide.md)  
> **測試目標**：驗證 P4-14 JVM 內嵌 ONNX Runtime + DJL Tokenizers（**零外部中間件**）的預設關閉隔離、缺檔降級（`FALLBACK_NOOP` vs `FAIL_FAST`）、本地模型載入與非結構化中文人名／地址／機構名（`PERSON_NAME`、`ADDRESS`、`ORGANIZATION`）掃描、L1 阻斷短路保護與零明文稽核。

---

## 1. 測試前須知（無需安裝任何中間件）

* **零額外服務**：P4-14 直接在 Spring Boot JVM 行程內透過 `ONNX Runtime Java` + `DJL HuggingFace Tokenizers` 以 CPU 執行推論，**不需要 Python 服務、不需要 Ollama**。
* **預設安全關閉（雙層開關與配置檔分工）**：主設定檔 [application.yml](../../src/main/resources/application.yml) 保存完整 `dlp.ai.*` 與 `dlp.ner.*` 參數且預設 `dlp.ai.enabled=false`、`dlp.ner.enabled=false`（零 ONNX 原生庫載入）；本機測試亦可搭配 [application-ai.yml](../../src/main/resources/application-ai.yml)（`ai` Profile 已預設開啟總開關 `dlp.ai.enabled=true`），再額外設定 `DLP_NER_ENABLED=true` 即可啟用 NER。
* **觸發 L2 NER 的三項必要條件**：
  1. 環境啟動同時開啟總開關 `DLP_AI_ENABLED=true` 與子開關 `DLP_NER_ENABLED=true` 且本地模型檔就緒。
  2. 套用策略的 `enabledTypes` 包含 `PERSON_NAME`、`ADDRESS` 或 `ORGANIZATION` 至少一項。
  3. 掃描請求明確傳入 **`"enableL2AiCheck": true`**，且 L1 前序掃描尚未達到 `blockThreshold`（若 L1 已達阻斷將直接短路略過 L2）。

---

## 2. 準備本地 BIO Token Classification ONNX 模型（本機實測選配）

`OnnxNerDetectionEngine` 支援任意標準 HuggingFace BIO / BIOES Token Classification ONNX 模型，並自動辨識 `labels.json` 陣列、扁平 `id2label` 物件或直接讀取 HuggingFace `config.json`。

若欲於本機進行真實繁體中文 NER 推論實測，可在具備離線模型匯出環境的機器上（一次匯出即可拷貝至內網）：

```bash
# 範例：使用 HuggingFace Optimum 將繁體中文 NER 模型匯出為 ONNX（含 tokenizer.json 與 config.json）
pip install optimum[onnxruntime] transformers
optimum-cli export onnx --model ckiplab/bert-base-chinese-ner --task token-classification ./models/ner/
```

確認 `./models/ner/` 目錄具備以下三個檔案即可直接啟動（`DLP_NER_LABELS_PATH` 可直接指向 `config.json`）：
* `./models/ner/model.onnx`
* `./models/ner/tokenizer.json`
* `./models/ner/config.json`（或自訂 `labels.json`）

---

## 3. 啟動模式驗證（3 種情境）

### 情境一：預設關閉（純 L1 零負擔）
```powershell
.\mvnw.cmd spring-boot:run
```
* **預期結果**：啟動日誌**不會**出現 `[DLP-NER]` 初始化訊息，純 L1 掃描與所有既有 API 毫秒級正常運行。

### 情境二：開啟 NER 但尚未放入模型檔（`FALLBACK_NOOP` 預設降級）
```powershell
$env:DLP_AI_ENABLED = "true"
$env:DLP_NER_ENABLED = "true"
$env:DLP_NER_MISSING_MODEL_BEHAVIOR = "FALLBACK_NOOP"
.\mvnw.cmd spring-boot:run
```
* **預期結果**：Console 印出警告並安全降級，**應用仍正常啟動**：
  ```text
  WARN  ... [DLP-NER] ONNX model file not found: .\models\ner\model.onnx — falling back to No-op (missingModelBehavior=FALLBACK_NOOP)
  INFO  ... [DLP-NER] Initialized OnnxNerDetectionEngine: active=false, labels=0, ...
  ```

### 情境三：開啟 NER ＋ 本地模型檔就緒（或驗證 `FAIL_FAST` 嚴格模式）
```powershell
$env:DLP_AI_ENABLED = "true"
$env:DLP_NER_ENABLED = "true"
$env:DLP_NER_MODEL_PATH = "./models/ner/model.onnx"
$env:DLP_NER_TOKENIZER_PATH = "./models/ner/tokenizer.json"
$env:DLP_NER_LABELS_PATH = "./models/ner/config.json"
$env:DLP_NER_MIN_CONFIDENCE = "0.70"
$env:DLP_NER_MISSING_MODEL_BEHAVIOR = "FAIL_FAST"
.\mvnw.cmd spring-boot:run
```
* **預期結果**：
  * 若檔案齊全：Console 印出 `Initialized OnnxNerDetectionEngine: active=true, labels=<N>, ...`。
  * 若檔案遺失：`FAIL_FAST` 於啟動期即拋出 `IllegalStateException` 阻止靜默帶病上線。

---

## 4. API 端對端實測劇本（需先完成情境三模型就緒啟動）

### 步驟一：建立啟用 L2 NER 分類的測試策略

呼叫 **`POST /api/v1/dlp/policies`**（記下回傳之 `<NER_POLICY_ID>`）：

```json
{
  "name": "l2-ner-demo-dlp",
  "description": "P4-14 非結構化人名／地址／機構名 NER 驗收策略",
  "enabled": true,
  "enabledTypes": ["TW_NATIONAL_ID", "PERSON_NAME", "ADDRESS", "ORGANIZATION"],
  "auditThreshold": 0.4,
  "maskThreshold": 0.7,
  "blockThreshold": 0.95,
  "defaultAction": "MASK",
  "maskingMode": "PARTIAL_MASK"
}
```

### 步驟二：驗證 L2 開關與非結構化實體遮罩

1. **未開 `enableL2AiCheck`（對照組）**：
   ```json
   {
     "policyId": "<NER_POLICY_ID>",
     "channel": "TEXT",
     "content": "請寄送合約至台北市信義區松仁路100號給收件人陳大文。",
     "enableL2AiCheck": false,
     "traceId": "p414-l2-off"
   }
   ```
   * **預期結果**：`action: "ALLOW"`（僅跑 L1，零 AI 耗損）。

2. **開啟 `enableL2AiCheck: true`（觸發本地 ONNX NER）**：
   ```json
   {
     "policyId": "<NER_POLICY_ID>",
     "channel": "TEXT",
     "content": "請寄送合約至台北市信義區松仁路100號給收件人陳大文。",
     "enableL2AiCheck": true,
     "traceId": "p414-l2-on"
   }
   ```
   * **預期結果**：
     * 命中 `PERSON_NAME`（`陳大文`）與 `ADDRESS`（`台北市信義區松仁路100號`），`detectorName: "ner-onnx"`。
     * `processedContent` 完成不可逆部分遮罩，且 `findings[].maskedSnippet` 不含原始姓名或完整地址明文。

3. **驗證 L1 已達阻斷時之短路保護**：
   * 送出含上下文身分證字號（L1 達 `1.00 >= blockThreshold`）之文本並帶 `"enableL2AiCheck": true`：
     * **預期結果**：L1 直接觸發 `BLOCK`，短路略過 ONNX NER 推論以節省 CPU 運算。

4. **透過 P3-13 稽核統計 API 檢視 `ner-onnx` 來源計數**：
   * 呼叫 **`GET /api/v1/dlp/audits/statistics`** → 確認 `countByDetector.ner-onnx` 與 `countBySensitivityType.PERSON_NAME` / `ADDRESS` 正確累計。

5. **檔案上傳整合 L2 ONNX NER（PDF / DOCX / TXT / ZIP）**：
   * 文件掃描端點同樣共用同一條分層管線，帶入 `enableL2AiCheck=true` 即可對 Tika 抽出的全文執行滑動視窗 NER 辨識（註：純掃描影像 PDF 尚未掛載 OCR，無法抽出文字者不會觸發 NER）：
   ```bash
   curl -X POST "http://localhost:8080/api/v1/dlp/inspections/document?policyId=<NER_POLICY_ID>&enableL2AiCheck=true&traceId=p414-doc-01" \
     -F "file=@customer-list.pdf"
   ```

---

## 5. 自動化測試回歸指令（無需下載模型檔即可執行）

```powershell
# 1. 執行 BIO 解碼器、標籤載入器與 ONNX 引擎降級／零明文適配測試
.\mvnw.cmd test "-Dtest=BioTagDecoderTests,OnnxNerDetectionEngineTests"

# 2. 執行全專案 75 項單元與整合測試回歸
.\mvnw.cmd clean test
```

對應測試原始碼：
* [BioTagDecoderTests.java](../../src/test/java/com/dlp/infrastructure/engine/detection/ner/BioTagDecoderTests.java)
* [OnnxNerDetectionEngineTests.java](../../src/test/java/com/dlp/infrastructure/engine/detection/ner/OnnxNerDetectionEngineTests.java)

---

## 6. 驗收核對清單

- [ ] 預設 `dlp.ner.enabled=false` 下不載入 ONNX 原生函式庫，`NerDetectorPort` 自動回退 No-op。
- [ ] `BioTagDecoder` 正確執行 Softmax、BIO/BIOES 區間合併、策略分類過濾、門檻過濾與跨滑動視窗去重。
- [ ] `NerLabelConfigLoader` 支援 JSON 陣列、扁平 `id2label` 與 HuggingFace `config.json` 三種標籤格式。
- [ ] 缺模型檔時 `FALLBACK_NOOP` 安全降級不影響啟動，`FAIL_FAST` 啟動期即刻報錯告警。
- [ ] `NerDetectorAdapter` 協調 `DataMaskingEngine` 產出零明文 `maskedSnippet`，落盤稽核表不留存原始姓名或地址。
