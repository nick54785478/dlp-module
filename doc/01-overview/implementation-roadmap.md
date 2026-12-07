# DLP 技術模組：功能實作優先序與落地路線圖

> 本文件彙整 [dlp-architecture-and-tech-stack.md](./dlp-architecture-and-tech-stack.md)、[outbound-ports.md](../02-architecture/outbound-ports.md)、[persistence-entity-design.md](../02-architecture/persistence-entity-design.md)、[exact-data-match-design.md](../02-architecture/exact-data-match-design.md)、[custom-pattern-rule-design.md](../02-architecture/custom-pattern-rule-design.md)、[policy-override-and-dictionary-db-design.md](../02-architecture/policy-override-and-dictionary-db-design.md) 與 [l2-local-ai-detection-design.md](../02-architecture/l2-local-ai-detection-design.md) 的設計內容，定義本專案各功能的實作先後順序、依賴關係、驗收標準與追蹤清單；完整中長期需求清單請參閱 [backlog.md](./backlog.md)。

---

## 1. 現況盤點（目前已完成基座）

- [x] **專案建置與容器化基座**：Spring Boot `4.1.0`、Java `21`、Maven Wrapper、多階段 `Dockerfile`（glibc 支援 ONNX/DJL 原生庫）與 `docker-compose/`（Ollama、模型初始化、ONNX 匯出器與本模組）已驗證通過。
- [x] **應用層契約與編排**：**28 個 Inbound Port（`*UseCase`）**、**19 個 Outbound Port（`*Port`）**、整併後之單一 `InspectionCommandService`（消除跨 `CommandService` 相依）與 `application/shared/{vo, command, query, dto, view, exception}`。
- [x] **持久化充血模型**：`PolicyEntity`、`PolicyRuleEntity`、`PatternRuleEntity`、`DictionaryKeywordEntity`、`EdmFingerprintEntity`、`InspectionAuditEntity`、`InspectionFindingEntity` 與對應 **7 個 `*JpaRepository`**（零公開 Setter 充血模型）。
- [x] **引擎與外部服務分層**：`infrastructure/engine/` 依領域切分（`detection/{model, pattern, dictionary, edm, ner}`、`extraction/model`、`masking`）與 `infrastructure/external/semantic/{model, support, exception}`；全專案 **79 / 79 單元與整合測試全數通過（`BUILD SUCCESS`）**。

---

## 2. 優先序排序原則

1. **依賴鏈優先**：先建立被下游共用的基礎能力（策略載入、去敏遮罩、稽核落盤），再組裝上層掃描 UseCase。
2. **最小可用閉環（MVP）優先**：於 P0 優先打通純文字掃描完整鏈路，儘早建立自動化回歸測試保護網。
3. **零 AI 能力先於 AI 能力**：確定性 L1 規則、詞典與檔案解析先完成並確立基準，再掛載需要本機模型與較高硬體資源的 L2 AI 辨識。
4. **No-op 漸進演進**：尚未實作之選配 Outbound Port 先透過 `config/` 提供預設 `@ConditionalOnMissingBean` No-op Adapter，確保每一階段皆可獨立編譯、啟動與全數測試通過（`BUILD SUCCESS`）。

---

## 3. 階段依賴關係圖

```mermaid
flowchart TD
    subgraph P0["P0: MVP 核心閉環 (純文字掃描)"]
        T1["1. 策略管理與持久化適配"]
        T2["2. 無金鑰不可逆遮罩引擎"]
        T3["3. 去敏稽核紀錄適配"]
        T4["4. L1 結構化規則與三段式評分"]
        T5["5. 純文字掃描編排 (InspectTextUseCase)"]
        T1 --> T5
        T2 --> T3
        T2 --> T5
        T3 --> T5
        T4 --> T5
    end

    subgraph P1["P1: L1 完整化、檔案解析與對外入口"]
        T6["6. L1 敏感詞典掃描 (Aho-Corasick)"]
        T7["7. 檔案解析與文件掃描 (Apache Tika)"]
        T8["8. 表現層入口與防腐組裝 (Presentation)"]
        T5 --> T6
        T5 --> T7
        T6 --> T8
        T7 --> T8
    end

    subgraph P2["P2: 企業名單比對與外部 KMS 委派"]
        T9["9. L1 企業精準名單比對 (EDM)"]
        T10["10. 外部 KMS / 加密服務委派"]
        T5 --> T9
        T5 --> T10
    end

    subgraph P3["P3: 規則動態化與資安治理閉環 (免發版維運)"]
        T11["11. 可自訂正則規則庫與熱重載 (PatternRuleEntity)"]
        T12["12. 策略覆寫生效與敏感詞典資料庫化"]
        T13["13. 去敏稽核紀錄查詢與統計 API"]
        T4 --> T11
        T9 --> T11
        T11 --> T12
        T6 --> T12
        T3 --> T13
    end

    subgraph P4["P4: L2 本地端 AI 進階辨識 (選配)"]
        T14["14. L2 本地 NER (ONNX Runtime + DJL)"]
        T15["15. L2 本地語意複檢 (Ollama + dlp.ai 總開關)"]
        T5 --> T14
        T14 --> T15
    end
```

---

## 4. 功能實作優先序明細

### P0：MVP 核心閉環（純文字掃描 + 策略 + 遮罩 + 稽核）

> **階段目標**：打通「讀取策略 → L1 規則偵測 → 不可逆遮罩 → 去敏稽核落盤」完整主鏈路，交付第一個端對端可用的核心功能 `InspectTextUseCase`。

| 優先序 | 任務項目 | 涉及元件 / Port | 核心交付與驗收標準 |
| :---: | :--- | :--- | :--- |
| **P0-1** | **策略管理與持久化適配** | `PolicyRepositoryPort`<br>`CreatePolicyUseCase`<br>`UpdatePolicyUseCase`<br>`GetPolicyUseCase`<br>`ListPolicyUseCase`<br>`PolicyRepositoryAdapter` | 1. 實作 `PolicyRepositoryAdapter` 對接 `PolicyJpaRepository` 與 `PolicyRuleJpaRepository`。<br>2. 實作 `PolicyDtoAssembler` 與策略 Command／Query Service。<br>3. 於 `config/` 提供預設台灣個資防護策略初始化。<br>4. 完成 4 個策略 UseCase 之 BDD Gherkin 單元／整合測試（含異常分支如重複名稱、查無策略）。 |
| **P0-2** | **無金鑰不可逆遮罩引擎** | `DataMaskerPort`<br>`infrastructure/engine/masking`<br>`DataMaskerAdapter` | 1. 實作 `PARTIAL_MASK`（如 `A12****789`）、`FULL_REDACT`（`[REDACTED]`）與 `ONE_WAY_HASH`（SHA-256）。<br>2. 正確處理重疊與相鄰 `TextSpan` 合併，避免索引偏移損毀文本。<br>3. 補齊邊界與中英文混雜字元測試。 |
| **P0-3** | **去敏稽核紀錄適配** | `AuditRecorderPort`<br>`infrastructure/persistence/{audit, finding}`<br>`AuditRecorderAdapter` | 1. 將 `RecordAuditCommand` 轉換為 `InspectionAuditEntity` 與 `InspectionFindingEntity` 落盤。<br>2. 驗證零明文原則：所有落盤證據片段皆為去敏後內容。 |
| **P0-4** | **L1 結構化規則與三段式評分** | `PatternDetectorPort`<br>`infrastructure/engine/detection/pattern`<br>`PatternDetectorAdapter` | 1. 以 Google RE2/J 實作線性正則偵測（防 ReDoS）。<br>2. 實作台灣身分證／居留證檢核碼、公司統一編號新制乘數檢核、信用卡 Luhn、手機／市話、Email、內部 IP、API Key／JWT／PEM 私鑰 + Shannon Entropy。<br>3. 實作上下文視窗關鍵字加權，整合 `PolicyRuleEntity.calculateScore` 三段式評分。<br>4. 補齊正例、假陽性排除與上下文加權測試。 |
| **P0-5** | **純文字掃描編排服務** | `InspectTextUseCase`<br>`InspectionCommandService`<br>`InspectionDtoAssembler`<br>`config/`（選配 No-op 預設註冊） | 1. 串接策略載入 → 並聯 L1 偵測 → 分數彙整 → `PolicyEntity.decideDisposition` → 遮罩／放行／阻斷 → 寫入去敏稽核。<br>2. 於 `config/` 為 P1～P3 尚未實作之 Port 註冊 `@ConditionalOnMissingBean` No-op Adapter。<br>3. 完成 `InspectTextUseCase` 完整 BDD Gherkin 整合測試（涵蓋 `ALLOW`、`AUDIT`、`MASK`、`BLOCK` 分支）。 |

---

### P1：L1 完整化、檔案解析與對外表現層

> **階段目標**：補齊所有無 AI 依賴的企業高頻功能（敏感詞典、Office／PDF／ZIP 檔案掃描），並建立標準表現層入口。

| 優先序 | 任務項目 | 涉及元件 / Port | 核心交付與驗收標準 |
| :---: | :--- | :--- | :--- |
| **P1-6** | **L1 敏感詞典掃描** | `DictionaryDetectorPort`<br>`infrastructure/engine/detection/dictionary`<br>`DictionaryDetectorAdapter` | 1. 以 Aho-Corasick 建立敏感詞典自動機（支援自訂機密標記、專案代號與設定檔載入）。<br>2. 覆蓋 No-op 占位，正式併入掃描管線並補齊測試。 |
| **P1-7** | **檔案解析與文件掃描** | `ContentExtractorPort`<br>`InspectDocumentUseCase`<br>`infrastructure/engine/extraction`<br>`ContentExtractorAdapter`<br>`InspectionCommandService` | 1. 以 Apache Tika 4.2.0 實作 Magic Bytes 真實 MIME 辨識與 PDF／Office／Email／ZIP 純文字抽取。<br>2. 內建安全上限：最大檔案體積、最大壓縮遞迴深度與 ZIP Bomb 防護。<br>3. 實作 `InspectDocumentUseCase` 複用掃描管線，補齊假副檔名繞過與大檔／惡意壓縮檔異常測試。 |
| **P1-8** | **表現層入口與防腐組裝** | `presentation/controller`<br>`presentation/resource/{in, out}`<br>`presentation/assembler` | 1. 實作嚴格遵守 `V + N + Resource`／`N + Ved + Resource` 規範之純資料載體與 `ResourceAssembler`。<br>2. 提供文字掃描、檔案上傳掃描與策略管理 REST API 及全域例外處理。<br>3. 補齊 `@WebMvcTest` 切片測試。 |

---

### P2：企業進階防護與外部系統邊界整合

> **階段目標**：補足企業專屬名單比對與可逆加密委派掛鉤。

| 優先序 | 任務項目 | 涉及元件 / Port | 核心交付與驗收標準 |
| :---: | :--- | :--- | :--- |
| **P2-9** | **L1 企業精準名單比對 (EDM)** | `ExactDataMatcherPort`<br>`infrastructure/engine/detection/edm`<br>`ExactDataMatcherAdapter` | 1. 以 Guava `BloomFilter` + Salted SHA-256 + 選配二次精準確認實作零明文精準名單比對（詳見 [exact-data-match-design.md](../02-architecture/exact-data-match-design.md)）。<br>2. 實作統一正規化（NFKC / 小寫 / 去分隔符）與智慧分詞，嚴守與 `DataMaskingEngine` 零耦合並補齊測試。 |
| **P2-10** | **外部 KMS / 加密委派整合** | `ExternalDataProtectorPort`<br>`infrastructure/external/kms`<br>`ExternalDataProtectorAdapter` | 1. 嚴守 DLP 不管金鑰邊界，對接 `DELEGATE_ENCRYPT` 處置分支（詳見 [external-kms-delegation-design.md](../02-architecture/external-kms-delegation-design.md)）。<br>2. 實作可配置之外部 KMS／Tokenization 服務呼叫轉接器（含逾時、失敗回退／阻斷策略與測試）。 |

---

### P3：規則動態化與資安治理閉環（免發版維運、零 AI 依賴）

> **階段目標**：遵循「零 AI 能力先於 AI 能力」原則，在 L1 三大偵測器（規則／詞典／EDM）與 KMS 邊界完備後，將硬編碼規則與詞典升級為可由維運人員熱管理的資料驅動平台，並補齊去敏稽核檢索能力，達成正式上線所需的治理閉環。詳細設計見 [custom-pattern-rule-design.md](../02-architecture/custom-pattern-rule-design.md) 與 [backlog.md](./backlog.md)。

| 優先序 | 任務項目 | 涉及元件 / Port | 核心交付與驗收標準 |
| :---: | :--- | :--- | :--- |
| **P3-11** | **可自訂正則規則庫與熱重載** | `PatternRuleEntity` (`dlp_pattern_rule`)<br>`PatternRuleRepositoryPort`<br>`PatternValidatorRegistry`<br>`DlpPatternRuleController` | 1. 建立 `dlp_pattern_rule` 充血模型並於啟動時冪等預載 12 條 `builtIn=true` 預設規則。<br>2. 寫入前以 RE2/J 預檢語法，並以 `AtomicReference` 原子切換記憶體快照，零 DB 掃描延遲。<br>3. 支援 `SHANNON_ENTROPY`、`LUHN` 等驗證器代碼，免改碼擴充多雲 API Key 與跨國格式規則。 |
| **P3-12** | **策略規則覆寫生效與敏感詞典資料庫化** | `PolicyRuleEntity` (`dlp_policy_rule`)<br>`DictionaryKeywordEntity`<br>`AhoCorasickDictionaryEngine` | 1. 讓 `dlp_policy_rule` 策略級微調（三段分數與上下文詞）於掃描期正式覆蓋全域規則預設值（詳見 [policy-override-and-dictionary-db-design.md](../02-architecture/policy-override-and-dictionary-db-design.md)）。<br>2. 將敏感詞典由 YAML 靜態載入升級為 DB 持久化＋REST 管理端點，異動時背景重建 `Trie` 並原子熱切換。 |
| **P3-13** | **去敏稽核紀錄檢索與統計 API** | `ListAuditUseCase` / `GetAuditUseCase`<br>`AuditQueryService`<br>`DlpAuditController` | 1. 提供依 `traceId`、策略、通道、處置動作與時間區間分頁查詢去敏稽核主檔與明細之唯讀 API。<br>2. 補齊統計摘要查詢與嚴格零明文回歸測試，取代人工進 H2 Console 查表。 |

---

### P4：L2 本地端 AI 進階辨識（選配能力）

> **階段目標**：在 L1 效能、誤報基準與規則治理體系穩定後，按需掛載本地 AI 模型補足非結構化人名、地址與語意機密盲區（先 NER 後語意複檢，符合執行期資料流依賴）。

| 優先序 | 任務項目 | 涉及元件 / Port | 核心交付與驗收標準 |
| :---: | :--- | :--- | :--- |
| **P4-14** | **L2 本地 NER 辨識** | `NerDetectorPort`<br>`infrastructure/engine/detection/ner`<br>`NerDetectorAdapter` | 1. 以 ONNX Runtime Java + DJL Tokenizers 載入本地 NER ONNX 模型辨識 `PERSON_NAME`、`ADDRESS`、`ORGANIZATION`（零中間件，詳見 [l2-local-ai-detection-design.md](../02-architecture/l2-local-ai-detection-design.md)）。<br>2. 以屬性開關控制啟停（預設關閉／無模型檔自動回退 No-op），不影響純 L1 環境啟動。 |
| **P4-15** | **L2 本地語意複檢** | `SemanticReviewerPort`<br>`infrastructure/external/semantic`<br>`SemanticReviewerAdapter` | 1. 以 Spring AI + 本地 Ollama 呼叫本地小模型（如 Qwen）進行合約／原始碼外洩語意複檢（承接 L1 + NER 去敏摘要，詳見 [l2-local-ai-detection-design.md](../02-architecture/l2-local-ai-detection-design.md)）。<br>2. 僅在 `enableL2AiCheck = true` 且未達阻斷門檻時觸發，具備防注入隔離、逾時控制與結構化輸出解析測試。 |

---

## 5. 實作進度追蹤清單

- [x] **P0-1**：策略管理與持久化適配（`PolicyRepositoryAdapter` + 4 個策略 UseCase + 預設策略 + BDD 測試）
- [x] **P0-2**：無金鑰不可逆遮罩引擎（`DataMaskerAdapter` + 區間合併 + 測試）
- [x] **P0-3**：去敏稽核紀錄適配（`AuditRecorderAdapter` + 零明文驗證測試）
- [x] **P0-4**：L1 結構化規則與三段式評分（`PatternDetectorAdapter` + 台灣個資／憑證規則 + 測試）
- [x] **P0-5**：純文字掃描編排服務（`InspectTextUseCase` + 選配 No-op 配置 + BDD 整合測試）
- [x] **P1-6**：L1 敏感詞典掃描（Aho-Corasick + `DictionaryDetectorAdapter`）
- [x] **P1-7**：檔案解析與文件掃描（Apache Tika + ZIP Bomb 防護 + `InspectDocumentUseCase`）
- [x] **P1-8**：表現層入口與防腐組裝（Resource + Assembler + Controller + MockMvc 測試）
- [x] **P2-9**：L1 企業精準名單比對（Guava `BloomFilter` + `ExactDataMatcherAdapter`）
- [~] **P2-10**：外部 KMS / 加密委派整合（**保留介面／按需接入**）：已保留單向 `ExternalDataProtectorPort.protect` 契約、Fail-Closed 501 與設計書 [external-kms-delegation-design.md](../02-architecture/external-kms-delegation-design.md)；僅於需「持久化可逆去識別化（假名化）＋授權再識別化」時才需對接實體 KMS／Vault（不可逆遮蔽與 EDM 單向指紋皆免 KMS，詳見 [outbound-ports.md](../02-architecture/outbound-ports.md#5-金融合規視角de-identification--re-identificationkms-邊界與-port-沿用指引)），與後續階段零相依。
- [x] **P3-11**：可自訂正則規則庫與開放式驗證器熱重載（`PatternRuleEntity` + `validator_config` JSON + 開放式 `PatternValidatorStrategy` 10 組內建含 `WEIGHTED_MODULO`/`MOD97_IBAN`/`CIDR_MATCH`/`SHANNON_ENTROPY` + 12 條預載 Default + `/api/v1/dlp/pattern-rules` & `/validators`，見 [custom-pattern-rule-design.md](../02-architecture/custom-pattern-rule-design.md)）
- [x] **P3-12**：策略規則覆寫生效與敏感詞典資料庫熱重載（`PolicyRuleEntity` 接入 L1 管線＋策略快取＋`/api/v1/dlp/policies/{policyId}/rules`；`DictionaryKeywordEntity`＋`AtomicReference` `Trie` 熱重載＋`/api/v1/dlp/dictionary-keywords`，見 [policy-override-and-dictionary-db-design.md](../02-architecture/policy-override-and-dictionary-db-design.md)）
- [x] **P3-13**：去敏稽核紀錄檢索與統計 API（`ListAuditUseCase` / `GetAuditUseCase` / `GetAuditStatisticsUseCase`、`AuditRepositoryPort`、`GET /api/v1/dlp/audits`、`/{inspectionId}` 與 `/statistics`，詳見 [audit-query-testing-guide.md](../04-testing/audit-query-testing-guide.md)）
- [x] **P4-14**：L2 本地 NER 辨識（JVM 內嵌 ONNX Runtime + DJL Tokenizers + `BioTagDecoder` + `NerDetectorAdapter` + 條件式啟用與缺檔降級，純文字與檔案掃描皆適用，詳見 [l2-local-ai-detection-design.md](../02-architecture/l2-local-ai-detection-design.md) 與 [l2-ner-testing-guide.md](../04-testing/l2-ner-testing-guide.md)）
- [x] **P4-15**：L2 本地語意複檢與外部 AI 總開關（`dlp.ai.enabled` 雙層開關 + `application-ai.yml` Profile + `OllamaSemanticReviewClient` + 防 Prompt Injection 隔離 + `SemanticReviewerAdapter` + 精簡零明文遮罩 + `DEGRADE_SKIP`/`FAIL_CLOSED_BLOCK` + Docker Compose 編排 + Mock Ollama BDD 測試，詳見 [l2-local-ai-detection-design.md](../02-architecture/l2-local-ai-detection-design.md) 與 [l2-semantic-testing-guide.md](../04-testing/l2-semantic-testing-guide.md)）

- [x] **BL-10**：EDM 企業精準名單指紋庫資料庫化與無鎖熱重載（`EdmFingerprintEntity` / `dlp_edm_fingerprint`、`allow-raw-import=false` 安全開關、`/api/v1/dlp/edm-fingerprints` 單筆與 `/batch` 批次匯入、`DlpDefaultEdmInitializer` 與無鎖 `BloomFilter` 熱重載，完成 L1 三大引擎 100% DB 驅動與 Function Configurable）

---

## 6. 後續延伸演進（Future Backlog 追蹤）

P0–P4 核心主線（除按需接入之 P2-10 外）與 **BL-10（EDM DB 化）**皆已完成並通過 79 項自動化測試；後續中長期增強項目統一收斂於 [backlog.md](./backlog.md)：

* **中長期項目（`BL-04`～`BL-09`）**：多國法規與多雲憑證規則包、開放式 `SensitivityType` 值物件演進、Flyway Schema 遷移與 PostgreSQL/MySQL 正式 Profile、Micrometer/Prometheus 可觀測性指標，以及掃描件／圖片 OCR 文字擷取擴充。
