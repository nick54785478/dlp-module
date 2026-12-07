# Outbound Port 用途與介面規格說明

> 本文件說明本 DLP 技術模組於 `com.dlp.application.port.out` 套件中定義之全部 **10 個 Outbound Port** 的設計原則、呼叫流程、各自職責、方法契約與對應技術選型，作為後續實作 `infrastructure/adapter` 時的對照依據。

---

## 1. 設計原則

1. **命名規範**：一律採用 **`N + Ver + Port`**（名詞 + 執行者動詞 + Port），持久化儲存庫亦允許使用 **`N + Repository + Port`**，明確表達該出站埠對應用層提供的單一能力。
2. **技術無關性（Hexagonal 邊界）**：所有 Outbound Port 的傳參與回傳型別僅允許使用純 Java 型別、`application.shared.{vo, command, query, dto}`，**嚴禁暴露任何框架、ORM、HTTP、檔案解析庫或 AI 推論引擎的技術物件**。
3. **可插拔與可裁剪**：將 L1 規則偵測、L2 本地 AI 偵測、不可逆遮罩與外部 KMS 委派各自獨立為埠，便於依不同導入場景替換適配器（Adapter）或按需關閉選配能力。

---

## 2. Outbound Port 協作流程總覽

```mermaid
flowchart TD
    UC["應用層 UseCase (InspectText / InspectDocument / Policy)"]

    UC --> P0["ContentExtractorPort (檔案格式辨識與文字抽取)"]
    UC --> P9["PolicyRepositoryPort (讀取 / 維護防護策略)"]

    subgraph L1["L1 快速偵測層"]
        P1["PatternDetectorPort (規則 / 校驗 / 熵值 / 上下文)"]
        P2["DictionaryDetectorPort (敏感詞典掃描)"]
        P3["ExactDataMatcherPort (精準機密名單 EDM)"]
    end

    subgraph L2["L2 進階偵測層 (選配)"]
        P4["NerDetectorPort (本地非結構化 NER)"]
        P5["SemanticReviewerPort (本地語意複檢)"]
    end

    subgraph ACT["處置與保護層"]
        P6["DataMaskerPort (無金鑰不可逆遮罩)"]
        P7["ExternalDataProtectorPort (委派外部 KMS 加密 / 代幣化)"]
    end

    UC --> P1
    UC --> P2
    UC --> P3
    UC -. "啟用 L2 時" .-> P4
    UC -. "高風險模糊語境時" .-> P5
    UC --> P6
    UC -. "需可逆保護時" .-> P7
    UC --> P8["AuditRecorderPort (寫入去敏稽核紀錄)"]
```

---

## 3. Outbound Port 總覽表

| 所屬階段 | Port 名稱 | 核心用途 | 預計對應技術 |
| :--- | :--- | :--- | :--- |
| **內容前處理** | `ContentExtractorPort` | 依 Magic Bytes 辨識真實檔案類型並抽取純文字 | Apache Tika（標準解析套件） |
| **L1 快速偵測** | `PatternDetectorPort` | 結構化個資／憑證正則比對、檢核碼校驗、資訊熵與上下文加權 | Google RE2/J + Checksum + Entropy |
| **L1 快速偵測** | `DictionaryDetectorPort` | 大量敏感關鍵字、機密標記與專案代號單次掃描 | Aho-Corasick |
| **L1 快速偵測** | `ExactDataMatcherPort` | 不存明文前提下的企業客戶／員工精準名單比對（EDM） | Google Guava `BloomFilter` + Hash |
| **L2 進階辨識** | `NerDetectorPort` | 辨識規則難以涵蓋的非結構化人名、地址、機構名（選配） | ONNX Runtime Java + DJL + GLiNER |
| **L2 進階辨識** | `SemanticReviewerPort` | 對高風險模糊文本（合約、原始碼）進行本地語意複檢（選配） | Spring AI + Ollama |
| **處置與保護** | `DataMaskerPort` | 執行部分遮罩、全遮蔽或單向雜湊等無金鑰不可逆去敏 | 純 Java 遮罩引擎 |
| **處置與保護** | `ExternalDataProtectorPort` | 將命中區間委派外部 KMS／加密服務進行可逆加密或代幣化 | 外部 KMS / Crypto 服務客戶端 |
| **策略存取** | `PolicyRepositoryPort` | 存取、查詢與維護 DLP 防護策略設定 | DB / YAML / 記憶體儲存適配器 |
| **稽核紀錄** | `AuditRecorderPort` | 輸出不含原始機敏明文的去敏稽核紀錄 | 結構化 Log / DB / SIEM 適配器 |

---

## 4. 各 Outbound Port 詳細說明

### 4.1 內容前處理階段

#### 1. `ContentExtractorPort`
* **檔案位置**：`com.dlp.application.port.out.ContentExtractorPort`
* **方法契約**：`ExtractedContentGottenResult extract(byte[] rawContent, String fileName)`
* **用途說明**：
  * 針對檔案掃描流程（`InspectDocumentUseCase`），依據檔案真實特徵位元組（Magic Bytes）辨識 MIME 類型，防止以竄改副檔名方式繞過檢查。
  * 自 PDF、Office（Word / Excel / PowerPoint）、Email 及壓縮檔中抽取可掃描純文字與基本中繼資料。
* **邊界與注意事項**：
  * 適配器實作須內建安全防護上限（最大檔案體積、壓縮檔最大遞迴層數與解壓膨脹比限制，防範 ZIP Bomb）。

---

### 4.2 L1 快速偵測階段（確定性與低延遲規則）

#### 2. `PatternDetectorPort`
* **檔案位置**：`com.dlp.application.port.out.PatternDetectorPort`
* **方法契約**：`List<DetectionFindingGottenResult> detect(String content, Set<SensitivityType> enabledTypes)`
* **用途說明**：
  * 執行三段式防誤報偵測的核心 L1 引擎：**線性正則初篩（RE2/J）→ 演算法校驗（台灣身分證檢核碼、統一編號乘數邏輯、信用卡 Luhn、API Key Shannon Entropy）→ 上下文視窗關鍵字加權**。
  * 僅針對本次策略啟用的 `enabledTypes` 執行掃描，控制毫秒級延遲。
* **邊界與注意事項**：
  * 禁止使用具指數級回溯風險的傳統正則寫法，避免 ReDoS 攻擊。

#### 3. `DictionaryDetectorPort`
* **檔案位置**：`com.dlp.application.port.out.DictionaryDetectorPort`
* **方法契約**：`List<DetectionFindingGottenResult> detect(String content)`
* **用途說明**：
  * 針對企業自訂敏感詞彙（例如「極機密」、「內部限閱」、機密專案代號、黑名單術語）進行單次掃描多模式匹配。
  * 透過 Aho-Corasick 自動機確保即使詞典規模達數千筆，掃描時間仍與詞典筆數無關。

#### 4. `ExactDataMatcherPort`
* **檔案位置**：`com.dlp.application.port.out.ExactDataMatcherPort`
* **方法契約**：`List<DetectionFindingGottenResult> detect(String content)`
* **用途說明**：
  * 實作企業精準名單比對（Exact Data Match, EDM），用以偵測既有客戶清冊、員工名冊或高機敏編號是否外洩。
  * 透過布隆過濾器（BloomFilter）搭配加鹽單向雜湊篩檢，**不在 DLP 模組內保存原始明文名單**。

---

### 4.3 L2 進階辨識階段（選配本地 AI）

#### 5. `NerDetectorPort`
* **檔案位置**：`com.dlp.application.port.out.NerDetectorPort`
* **方法契約**：`List<DetectionFindingGottenResult> detect(String content, Set<SensitivityType> enabledTypes)`
* **用途說明**：
  * 彌補正規表達式與詞典的盲區，使用本地端輕量 NER 模型（如透過 ONNX Runtime Java + DJL 載入 GLiNER 模型）辨識非結構化自然人姓名（`PERSON_NAME`）、實體地址（`ADDRESS`）與機構名稱（`ORGANIZATION`）。
* **邊界與注意事項**：
  * 屬於選配能力，僅在掃描指令開啟 `enableL2AiCheck` 且尚未達到阻斷門檻時呼叫；可提供預設 No-op 適配器供純規則部署使用。

#### 6. `SemanticReviewerPort`
* **檔案位置**：`com.dlp.application.port.out.SemanticReviewerPort`
* **方法契約**：`List<DetectionFindingGottenResult> review(String content, List<DetectionFindingGottenResult> preliminaryFindings)`
* **用途說明**：
  * 針對規則與 NER 無法明確判斷的語意層級外洩風險（例如商業合約關鍵條款、專利設計、核心原始碼外流），呼叫本地小型語言模型（如透過 Spring AI + Ollama）進行第二階段複檢。
  * 可同時傳入 L1 初步命中清單作為判斷語境，提升準確率。
* **邊界與注意事項**：
  * 僅支援本地部署模型，嚴禁將原始資料送往外部雲端 LLM API；未啟用時同樣可由 No-op 適配器承接。

---

### 4.4 處置與保護階段

#### 7. `DataMaskerPort`
* **檔案位置**：`com.dlp.application.port.out.DataMaskerPort`
* **方法契約**：`String mask(String originalContent, List<DetectionFindingGottenResult> findings, MaskingMode maskingMode)`
* **用途說明**：
  * 當策略判定為 `MASK` 時，依命中區間（`TextSpan`）與指定的無金鑰遮罩模式（`PARTIAL_MASK`、`FULL_REDACT`、`ONE_WAY_HASH`），將機敏明文替換為不可逆的去敏字串。
* **邊界與注意事項**：
  * 適配器須妥善處理重疊或相鄰命中區間的合併，避免索引偏移造成文字損毀。

#### 8. `ExternalDataProtectorPort`
* **檔案位置**：`com.dlp.application.port.out.ExternalDataProtectorPort`
* **方法契約**：`ProtectionGottenResult protect(String originalContent, List<DetectionFindingGottenResult> findings, String traceId)`
* **用途說明**：
  * 當策略判定為 `DELEGATE_ENCRYPT`（需要可逆加密、保留格式加密 FPE 或可逆代幣化 Tokenization）時，由本埠將命中的機敏區間委派給外部獨立的 **KMS／加密服務** 處理，並回填保護後文本。
* **邊界與注意事項**：
  * **嚴守 DLP 與 KMS 職責邊界**：本埠僅作為委派介面，DLP 模組本身絕不保管主金鑰，也不承擔金鑰產生、輪替與撤銷職責。

---

### 4.5 策略存取與稽核階段

#### 9. `PolicyRepositoryPort`
* **檔案位置**：`com.dlp.application.port.out.PolicyRepositoryPort`
* **方法契約**：
  * `PolicyGottenResult save(PolicyGottenResult policy)`
  * `Optional<PolicyGottenResult> findById(PolicyId policyId)`
  * `Optional<PolicyGottenResult> findDefaultPolicy()`
  * `PolicySearchedResult search(ListPolicyQuery query)`
* **用途說明**：
  * 隔離防護策略的持久化細節，提供策略建立、更新、單筆讀取、預設策略取得與條件檢索能力。
  * 可依宿主系統需求由記憶體／YAML 設定檔適配器（輕量嵌入）或資料庫適配器（動態管理）實作。

#### 10. `AuditRecorderPort`
* **檔案位置**：`com.dlp.application.port.out.AuditRecorderPort`
* **方法契約**：`void record(RecordAuditCommand command)`
* **用途說明**：
  * 當掃描結果產生告警（`AUDIT`）、遮罩（`MASK`）、委派加密（`DELEGATE_ENCRYPT`）或阻斷（`BLOCK`）時，將風險摘要、追蹤識別碼與已遮罩證據片段落地至日誌、資料庫或企業 SIEM。
* **邊界與注意事項**：
  * **稽核隱私原則**：禁止在稽核紀錄中保存任何未去敏的原始機敏明文，避免稽核系統本身成為二次外洩破口。

---

## 5. 金融合規視角：De-identification / Re-identification、KMS 邊界與 Port 沿用指引

依據台灣金融業常見合規基準（金管會／銀行公會安控基準、個資法／CNS 29100、ISO 20889、PCI-DSS、ISO 27001），應明確區分**「去識別化目的（De-identification / Re-identification）」**與**「底層金鑰基礎設施（KMS）」**，並依資料生命週期決定是否需要 KMS：

### 5.1 三種去識別化／再識別化模式與 KMS 需求矩陣

| 隱私處理模式 | 技術手段 | 是否支援 Re-identification（還原） | 是否需要 KMS | 適用場景與系統歸屬 |
| :--- | :--- | :---: | :---: | :--- |
| **1. 不可逆去識別化（匿名化）**<br>*(Irreversible De-identification)* | `PARTIAL_MASK`、`FULL_REDACT`、`ONE_WAY_HASH`、EDM 單向 `Salted SHA-256` | **不可還原** | **不需要** | 畫面打碼、報表匯出、系統日誌、SIT/UAT 測試資料去敏、單純遮蔽型 AI Prompt、EDM 指紋索引庫（`BL-10`）；由 **`dlp-module` 內建（`DataMaskerPort` / `BloomFilterEdmEngine`）**完成 |
| **2. 暫態可逆去識別化＋再識別化**<br>*(Ephemeral De-id + Re-id)* | 單次請求內暫態 Placeholder 對照（如 `陳大文` ↔ `[PERSON_1]`），回應後即銷毀 | **僅單次請求／短 TTL 內還原** | **通常不需要企業 KMS** | **AI 對話代理（AI Prompt Proxy）**：呼叫 DLP 取得 `findings` 區間後，由 **AI Gateway / Proxy 層**於記憶體或短 TTL 加密快取完成暫態替換與回填，不落盤為長期密文 |
| **3. 持久化可逆去識別化（假名化）＋授權再識別化**<br>*(Persistent Pseudonymization + Authorized Re-id)* | 欄位級加密（AES-GCM、保留格式加密 FPE）、Token Vault 代幣化 | **可長期授權還原** | **必須使用 KMS / HSM** | 銀行核心資料庫加密儲存、跨系統機密交換、Tokenization；**DLP 僅單向委派加密（`ExternalDataProtectorPort.protect`）**，授權還原（Re-identification）由業務系統直接向 KMS 申請 |

> **合規提醒（法規效力差異）**：依 GDPR 與台灣個資法實務，凡持有金鑰或對照表即可再識別化（Re-identification）的假名化資料**仍屬於個人資料**，故持久化可逆保護嚴禁將金鑰寫死於應用程式或與 DLP 共置，必須落實「DLP 偵測去敏」與「KMS 金鑰還原」的職責分離（Separation of Duties）。

### 5.2 Outbound Port 沿用原則（不需額外建立輕量 Outbound Port）

1. **不可逆遮蔽 → 直接沿用 `DataMaskerPort`**：已為單一方法極簡契約，涵蓋所有不可逆打碼場景。
2. **持久化可逆加密／代幣化 → 直接沿用 `ExternalDataProtectorPort`**：已為單一方法委派契約，未來接入 HashiCorp Vault、企業 KMS 或 Tokenization Gateway 時，僅需實作 `ExternalDataProtectorAdapter` 覆蓋預設 No-op 即可。
3. **嚴禁於 DLP 新增解密還原 Port（Separation of Duties）**：DLP 僅於外送或寫入路徑單向委派 `protect(...)`；**不在 DLP 內暴露 `decrypt` / `detokenize`（Re-identification）介面**。若高權限業務人員確需調閱明文，應由業務系統直接攜帶使用者憑證向 KMS / Crypto Service 申請解密並留存明文調閱稽核軌跡，避免 DLP 成為可反解所有密文的集中破口。

### 5.3 業務資料遮蔽三種場景與 Inbound Port 選用對照

| 業務存取情境 | 建議作法 | 是否需要新增 Port |
| :--- | :--- | :--- |
| **結構化已知欄位遮罩**<br>（如 DB 查出之 `customer.idNo`、`phone`） | 由業務層 DTO／序列化器依權限直接遮蔽（或複用 `DataMaskingEngine.maskSegment`），免進 DLP 掃描管線亦不產生資安外洩稽核噪音 | **不需要** |
| **非結構化自由文字「純脫敏、不阻斷」**<br>（如工單備註顯示、客服摘要匯出） | 現行 `InspectTextUseCase` 達 `blockThreshold` 會回傳 `BLOCK`（`processedContent = null`）；若需強制打碼且不記外洩告警，可於 `port/in/` 擴充輕量 **`DeidentifyTextUseCase`**，內部複用既有偵測埠與 `DataMaskerPort` | **選配新增 Inbound UseCase**（Outbound Port 維持沿用） |
| **寫入／交換前需持久化可逆保護（後續須還原）**<br>（如核心入庫欄位加密、跨系統交換） | 透過既有 `InspectTextUseCase` / `InspectDocumentUseCase` 搭配策略 `DELEGATE_ENCRYPT`，經由 `ExternalDataProtectorPort` 委派外部 KMS 處理 | **不需要**（直接沿用 `ExternalDataProtectorPort`） |

> 外部 KMS 批次加密契約、區間合併回填與失敗策略詳見 [external-kms-delegation-design.md](./external-kms-delegation-design.md)。
