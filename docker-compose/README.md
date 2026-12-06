# dlp-module Docker Compose 操作指南（L2 本地 AI 與容器化部署）

本目錄提供 `dlp-module` 搭配 **P4-14（ONNX NER 模型匯出）** 與 **P4-15（本地 Ollama 語意複檢中間件）** 的一鍵 Docker Compose 編排環境，免去本機手動安裝 Ollama 或 Python 環境的負擔。

---

## 檔案說明

| 檔案 | 用途 |
| :--- | :--- |
| [docker-compose.yml](./docker-compose.yml) | 定義 `ollama`（推論中間件）、`ollama-init`（模型拉取）、`ner-model-exporter`（ONNX 匯出工具）與 `dlp-module`（主服務）四組服務 |
| [.env.example](./.env.example) | 環境變數範本（複製為 `.env` 即可客製埠號、模型名稱與開關） |
| [../Dockerfile](../Dockerfile) | 專案根目錄之多階段 Java 21 映像建置檔（採 glibc JRE 基底確保 ONNX／DJL 原生庫正常載入） |

---

## 常用情境指令（於專案根目錄執行）

### 情境一：只啟動 Ollama 中間件（本機 IDE／Maven 開發最常用）

讓 Spring Boot 直接在本機（`.\mvnw.cmd spring-boot:run`）跑，僅以容器提供 `http://localhost:11434` 的 Ollama 服務：

```powershell
# 1. 背景啟動 Ollama 服務
docker compose -f docker-compose/docker-compose.yml up -d ollama

# 2. 拉取本地語意複檢小模型（預設 qwen2.5:3b，儲存在 ollama-data Volume 不會因重建遺失）
docker compose -f docker-compose/docker-compose.yml --profile pull-model run --rm ollama-init

# 3. 驗證 Ollama 模型清單
curl http://localhost:11434/api/tags
```

---

### 情境二：免裝本機 Python，一鍵匯出 P4-14 繁中 NER ONNX 模型

透過一次性容器將 HuggingFace 繁體中文 NER 模型（預設 `ckiplab/bert-base-chinese-ner`）匯出至專案根目錄下的 `./models/ner/`（已加入 `.gitignore` 不會誤推至 Git）：

```powershell
docker compose -f docker-compose/docker-compose.yml --profile export-ner run --rm ner-model-exporter
```

匯出完成後即可直接於本機啟用 P4-14 ONNX NER（須同時開啟總開關 `DLP_AI_ENABLED=true`）：

```powershell
$env:DLP_AI_ENABLED = "true"
$env:DLP_NER_ENABLED = "true"
$env:DLP_NER_MODEL_PATH = "./models/ner/model.onnx"
$env:DLP_NER_TOKENIZER_PATH = "./models/ner/tokenizer.json"
$env:DLP_NER_LABELS_PATH = "./models/ner/config.json"
.\mvnw.cmd spring-boot:run
```

---

### 情境三：全容器化啟動（`dlp-module` ＋ `ollama`）

```powershell
# （選配）先複製環境變數範本並依需求開啟 DLP_NER_ENABLED / DLP_SEMANTIC_ENABLED
Copy-Item docker-compose/.env.example docker-compose/.env

# 建置並啟動 dlp-module 與 ollama
docker compose -f docker-compose/docker-compose.yml --profile app up -d --build

# 檢視服務健康狀態
docker compose -f docker-compose/docker-compose.yml --profile app ps
```

啟動後可存取：
* **Swagger UI**：`http://localhost:8080/swagger-ui.html`
* **Health Check**：`http://localhost:8080/actuator/health`
* **Ollama API**：`http://localhost:11434/api/tags`

---

## 搬移至獨立基礎設施目錄統一管理

若您希望將容器集中放置於獨立中間件目錄（例如 `D:\桌面\中間件\dlp`）統一管理，只需 3 個步驟：

1. **僅複製兩個檔案**（`Dockerfile` 留在專案根目錄即可，**無需複製**）：
   * `docker-compose.yml` → `<獨立目錄>/docker-compose.yml`
   * `.env.example` → `<獨立目錄>/.env`
2. **修改 `.env` 路徑（請使用正斜線 `/` 避免反斜線跳脫）**：
   ```dotenv
   # 指向 dlp-module 專案根目錄（--profile app 建置映像時自動讀取該處 Dockerfile）
   DLP_PROJECT_DIR=D:/桌面/ModuleWorkSpace/dlp-module

   # 模型檔目錄（二選一）：
   # 方案 A（推薦）：直接寫回專案 ./models，本機 mvnw spring-boot:run 零設定即可讀取
   DLP_MODELS_DIR=D:/桌面/ModuleWorkSpace/dlp-module/models
   # 方案 B（集中存放於獨立中間件目錄）：
   # DLP_MODELS_DIR=./models
   ```
3. **於獨立目錄內直接啟動（無須加 `-f`）**：
   ```powershell
   # 日常啟動：只會啟動常駐的 ollama（localhost:11434），不會誤觸發一次性工具或重編譯主程式
   docker compose up -d

   # 【首次限定】拉取本地語意複檢模型（儲存在 ollama-data Volume，日後重啟免重拉）
   docker compose --profile pull-model run --rm ollama-init

   # 【首次限定／選配】免裝 Python 一鍵匯出 P4-14 繁中 NER ONNX 模型
   docker compose --profile export-ner run --rm ner-model-exporter
   ```

完成首次模型準備後，日後開關服務只需執行 **`docker compose up -d`** / **`docker compose down`**。

---

## 停止與清理

```powershell
# 停止容器（保留已下載的模型 Volume，下次啟動免重載）
docker compose -f docker-compose/docker-compose.yml --profile app down

# 若要連同 Ollama 模型與 HuggingFace 快取 Volume 一併清空
docker compose -f docker-compose/docker-compose.yml --profile app down -v
```
