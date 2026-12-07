# DLP 技術模組文件總目錄

本目錄收錄 `dlp-module`（地端敏感資料外洩防護技術模組）的專案總覽、架構設計、業務計分機制維護手冊與 API 測試指南，依閱讀對象與維護職責分為四大類。

---

## 目錄結構

```text
doc/
├── README.md                                        # 本文件：總目錄與角色閱讀導覽
├── 01-overview/                                     # 01. 專案總覽、路線圖與 Backlog
│   ├── dlp-architecture-and-tech-stack.md           # 系統架構定位、設計依據與技術棧規劃
│   ├── implementation-roadmap.md                    # P0–P4 功能實作優先序與驗收追蹤
│   └── backlog.md                                   # 產品與技術 Backlog（P3 動態規則庫、跨國擴充與維運項目）
├── 02-architecture/                                 # 02. 系統與資料設計
│   ├── outbound-ports.md                            # Application 層 10 個 Outbound Port 契約設計
│   ├── persistence-entity-design.md                 # 6 張持久化資料表與充血 Entity 設計說明（含 PatternRule / DictionaryKeyword）
│   ├── exact-data-match-design.md                   # P2-9 L1 企業精準名單比對（Guava BloomFilter + Salted SHA-256）設計書
│   ├── external-kms-delegation-design.md            # P2-10 外部 KMS／加密委派整合（ExternalDataProtectorPort）設計書
│   ├── custom-pattern-rule-design.md                # P3-11 可自訂正則規則庫（PatternRuleEntity + PatternValidatorStrategy）設計書
│   ├── policy-override-and-dictionary-db-design.md  # P3-12 策略級規則覆寫與敏感詞典資料庫化（DictionaryKeywordEntity）設計書
│   └── l2-local-ai-detection-design.md              # P4-14/P4-15 L2 本地 AI 進階辨識層（ONNX NER + Ollama 語意複檢）設計書
├── 03-mechanism/                                    # 03. 業務偵測、計分與處置維護手冊
│   ├── text-inspection-mechanism-maintenance.md     # 純文字掃描、計分與處置機制總覽
│   ├── dictionary-detection-mechanism.md            # P1-6 L1 敏感詞典（Aho-Corasick）運作模式手冊
│   ├── edm-detection-mechanism.md                   # P2-9 L1 企業精準名單比對（EDM）運作模式與維護手冊
│   └── scoring/                                     # 四階段計分細部維護手冊
│       ├── stage-1-format-screening.md              # 階段一：格式初篩與基礎分
│       ├── stage-2-algorithmic-validation.md        # 階段二：確定性演算法校驗與資訊熵過濾
│       ├── stage-3-context-window-scoring.md        # 階段三：上下文視窗加權與單筆分數封頂
│       └── stage-4-aggregation-and-disposition.md   # 階段四：風險彙整、四段門檻決策與處置規則
└── 04-testing/                                      # 04. 開發與驗收測試指南
    ├── api-testing-guide.md                         # 本機啟動、Swagger UI、H2 Console 與 cURL 測試範例
    ├── dictionary-testing-guide.md                  # P1-6 敏感詞典（Aho-Corasick）專項測試與驗收劇本
    ├── document-testing-guide.md                    # P1-7/P1-8 檔案 DLP 掃描與安全邊界專項測試指南
    ├── edm-testing-guide.md                         # P2-9 / BL-10 企業精準名單（EDM）DB 熱重載、批次匯入與掃描完整測試指南
    ├── policy-override-and-dictionary-db-testing-guide.md # P3-12 策略級規則覆寫與敏感詞典資料庫熱重載測試指南
    ├── audit-query-testing-guide.md                 # P3-13 去敏稽核紀錄檢索與多維度統計 API 測試指南
    ├── l2-ner-testing-guide.md                      # P4-14 L2 本地 ONNX NER（JVM 內嵌推論零中間件）測試指南
    ├── l2-semantic-testing-guide.md                 # P4-15 L2 本地 Ollama 語意複檢與外部 AI 總開關測試指南
    └── templates/                                   # 11 份檔案 DLP 測試範本（TXT/CSV/HTML/ZIP/PDF/假副檔名/ZIP Bomb）
```

---

## 分類文件一覽

### 01. 專案總覽與路線圖（`01-overview/`）

| 文件 | 說明 |
| :--- | :--- |
| [dlp-architecture-and-tech-stack.md](./01-overview/dlp-architecture-and-tech-stack.md) | 專案模組定位（DLP 與 KMS 職責邊界）、雙層辨識流程（L1/L2）、業界參考標準與開源技術棧選型依據。 |
| [implementation-roadmap.md](./01-overview/implementation-roadmap.md) | P0（MVP 文字掃描閉環）至 P4（本機 AI 語意覆核）的階段依賴關係、功能拆分與驗收清單。 |
| [backlog.md](./01-overview/backlog.md) | 產品與技術 Backlog：追蹤 P2–P4 主線與跨國／多雲規則包、Flyway、可觀測性、OCR 等延伸項目。 |

### 02. 系統與資料設計（`02-architecture/`）

| 文件 | 說明 |
| :--- | :--- |
| [outbound-ports.md](./02-architecture/outbound-ports.md) | 六角形架構下 10 個 Outbound Port 的職責邊界、輸入輸出契約與技術隔離規範。 |
| [persistence-entity-design.md](./02-architecture/persistence-entity-design.md) | 策略（`PolicyEntity`）、策略覆寫（`PolicyRuleEntity`）、全域正則規則庫（`PatternRuleEntity`）、敏感詞典（`DictionaryKeywordEntity`）、稽核主檔（`InspectionAuditEntity`）與命中明細（`InspectionFindingEntity`）6 張表之欄位語意、零明文原則與實際業務場景範例。 |
| [exact-data-match-design.md](./02-architecture/exact-data-match-design.md) | **P2-9 設計規格書**：企業精準名單比對（EDM），涵蓋雙階段 BloomFilter + 精準雜湊確認、防彩虹表 Salted SHA-256、NFKC 正規化分詞與效能估算。 |
| [external-kms-delegation-design.md](./02-architecture/external-kms-delegation-design.md) | **P2-10 設計規格書**：外部 KMS／加密委派整合（零金鑰託管邊界、批次 REST 契約、區間合併回填、逾時重試與 `FAIL_CLOSED`／`FALLBACK_MASK` 失敗策略）。 |
| [custom-pattern-rule-design.md](./02-architecture/custom-pattern-rule-design.md) | **P3-11 設計規格書**：可自訂正則規則庫與開放式驗證器（`PatternRuleEntity`、`validator_config` JSON、`PatternValidatorStrategy` 參數化引擎／外掛擴充、12 條預載 Default、RE2/J 預檢與無鎖熱重載）。 |
| [policy-override-and-dictionary-db-design.md](./02-architecture/policy-override-and-dictionary-db-design.md) | **P3-12 設計規格書**：策略級規則覆寫生效（`PolicyRuleEntity` 接入管線 + Upsert API）與敏感詞典資料庫化（`DictionaryKeywordEntity` + `AtomicReference` 無鎖 `Trie` 熱重載）。 |
| [l2-local-ai-detection-design.md](./02-architecture/l2-local-ai-detection-design.md) | **P4-14 / P4-15 設計規格書**：L2 本地端 AI 進階辨識層（JVM 內嵌 ONNX Runtime + DJL Tokenizers 零中間件 NER、本機 Ollama 結構化語意複檢、防 Prompt Injection 與失敗降級策略）。 |

### 03. 業務偵測、計分與處置維護手冊（`03-mechanism/`）

> 總覽文件聚焦於**業務規則與計分公式**；`scoring/` 內四份階段手冊同時整合**原始碼位置對照與核心 Java 實作片段**，方便業務維運與工程師雙向追蹤。

| 文件 | 說明 |
| :--- | :--- |
| [text-inspection-mechanism-maintenance.md](./03-mechanism/text-inspection-mechanism-maintenance.md) | 純文字機敏資料掃描的端到端生命週期、四階段評分總覽、去敏策略與異常調校 SOP。 |
| [dictionary-detection-mechanism.md](./03-mechanism/dictionary-detection-mechanism.md) | **P1-6 敏感詞典模組**：Aho-Corasick 自動機原理、重疊最長匹配、策略開關整合、外部化詞庫配置與對應程式碼實作。 |
| [edm-detection-mechanism.md](./03-mechanism/edm-detection-mechanism.md) | **P2-9 企業精準名單模組（EDM）**：Guava BloomFilter 雙階段查詢、Salted SHA-256 防彩虹表與 NFKC 正規化、三類分詞、13 項環境變數維運對照、鹽值輪替 SOP 與故障排除矩陣。 |
| [scoring/stage-1-format-screening.md](./03-mechanism/scoring/stage-1-format-screening.md) | **階段一**：12 類內建格式規則明細、中英文詞邊界行為、基礎分準則，以及 RE2/J 初篩與規則表程式碼實作。 |
| [scoring/stage-2-algorithmic-validation.md](./03-mechanism/scoring/stage-2-algorithmic-validation.md) | **階段二**：台灣身分證縣市表、新舊居留證、2023 統一編號新制、Luhn、私有 IP、資訊熵公式、手算範例與對應驗證器程式碼。 |
| [scoring/stage-3-context-window-scoring.md](./03-mechanism/scoring/stage-3-context-window-scoring.md) | **階段三**：±32 字元上下文視窗截取公式、12 類中英文關聯關鍵字表、三位四捨五入封頂、證據去敏與對應程式碼實作。 |
| [scoring/stage-4-aggregation-and-disposition.md](./03-mechanism/scoring/stage-4-aggregation-and-disposition.md) | **階段四**：最高分彙整原則、四段門檻開閉區間、L2 短路、3 套預設策略矩陣，以及決策／遮罩引擎對應程式碼。 |

### 04. 開發與驗收測試指南（`04-testing/`）

| 文件 | 說明 |
| :--- | :--- |
| [api-testing-guide.md](./04-testing/api-testing-guide.md) | 本機啟動步驟、預設預載資料、OpenAPI / Swagger UI 與 H2 Console 入口，以及文字掃描、檔案掃描與策略 CRUD 的完整測試腳本。 |
| [dictionary-testing-guide.md](./04-testing/dictionary-testing-guide.md) | **敏感詞典專項測試**：策略開關隔離、兩級權重計分、中英文大小寫、RE2/J 跨引擎匯流、檔案上傳聯動、自訂詞庫與 H2 稽核驗證 SQL。 |
| [document-testing-guide.md](./04-testing/document-testing-guide.md) | **檔案 DLP 專項測試**：對接 11 份現成範本檔，完整涵蓋 TXT/CSV/HTML/PDF/ZIP 抽字、假副檔名識破、空檔／大檔／深層巢狀／ZIP Bomb 防護、批次測試腳本與 H2 稽核驗證。 |
| [edm-testing-guide.md](./04-testing/edm-testing-guide.md) | **P2-9 / BL-10 EDM 精準名單與 DB 熱重載完整測試**：一站式涵蓋移除 `seed-values` 後之 `/api/v1/dlp/edm-fingerprints` 零明文批次匯入、`allow-raw-import` 防護、`inspections/text` 跨引擎升級與防變形測試、停用／刪除即時熱重載、CSV 聯動、CJK N-gram 與 H2 零明文驗證 SQL。 |
| [policy-override-and-dictionary-db-testing-guide.md](./04-testing/policy-override-and-dictionary-db-testing-guide.md) | **P3-12 策略覆寫與詞典熱重載專項測試**：涵蓋策略級三段評分覆寫、關鍵字空／非空語意、單項停用與還原、敏感詞典 DB 持久化與 `AtomicReference` 無鎖熱重載、PowerShell 一鍵腳本與 H2 驗證 SQL。 |
| [audit-query-testing-guide.md](./04-testing/audit-query-testing-guide.md) | **P3-13 去敏稽核查詢與統計專項測試**：涵蓋多條件分頁檢索、單筆事件與去敏明細查詢、多維度風險統計摘要、嚴格零明文驗證與 PowerShell 一鍵驗收腳本。 |
| [l2-ner-testing-guide.md](./04-testing/l2-ner-testing-guide.md) | **P4-14 L2 本地 ONNX NER 專項測試**：涵蓋零中間件 JVM 內嵌啟動、離線模型匯出指引、`FALLBACK_NOOP`/`FAIL_FAST` 降級驗證、L1 短路保護與自動化回歸指令。 |
| [l2-semantic-testing-guide.md](./04-testing/l2-semantic-testing-guide.md) | **P4-15 L2 本地 Ollama 語意複檢與 AI 總開關測試**：涵蓋 `dlp.ai.enabled` 雙層開關保護、Docker Compose Ollama 啟動、商業合約語意攔截、防注入隔離、`DEGRADE_SKIP`/`FAIL_CLOSED_BLOCK` 降級與 Mock 伺服器自動化測試。 |
| [templates/README.md](./04-testing/templates/README.md) | **檔案 DLP 測試範本集**：收錄 11 份可直接上傳測試的範本檔（TXT、CSV、HTML、PDF、ZIP、假副檔名、深層巢狀與無害模擬 ZIP Bomb）與預期結果對照。 |

---

## 依角色建議閱讀路徑

| 閱讀角色 | 建議閱讀順序 |
| :--- | :--- |
| **新進後端開發者** | 1. [架構與技術棧](./01-overview/dlp-architecture-and-tech-stack.md) → 2. [實作路線圖](./01-overview/implementation-roadmap.md) → 3. [Outbound Ports](./02-architecture/outbound-ports.md) → 4. [持久化設計](./02-architecture/persistence-entity-design.md) → 5. [API 測試指南](./04-testing/api-testing-guide.md) |
| **資安規則與策略維運人員** | 1. [掃描與計分總覽](./03-mechanism/text-inspection-mechanism-maintenance.md) → 2. [階段一](./03-mechanism/scoring/stage-1-format-screening.md) ~ [階段四](./03-mechanism/scoring/stage-4-aggregation-and-disposition.md) 細部手冊 → 3. [資料表用途說明](./02-architecture/persistence-entity-design.md) |
| **QA／系統整合驗收人員** | 1. [API 測試指南](./04-testing/api-testing-guide.md) → 2. [階段四：處置與策略矩陣](./03-mechanism/scoring/stage-4-aggregation-and-disposition.md) → 3. [實作路線圖](./01-overview/implementation-roadmap.md) |
