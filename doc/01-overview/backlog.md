# DLP 技術模組產品與技術 Backlog

> 本文件追蹤 `dlp-module` 尚未排入當前開發迭代、或排定於後續里程碑落地的架構升級、跨國／多雲擴充、維運治理與可觀測性需求。  
> 現行階段主線與驗收標準請參照 [功能實作優先序與落地路線圖](./implementation-roadmap.md)。

---

## 狀態圖例

| 狀態 | 說明 |
| :---: | :--- |
| **`Next`** | 下一個即將啟動的主線開發項目 |
| **`In Progress`** | 目前進行中的開發項目 |
| **`Deferred`** | 已保留契約與設計書，與後續功能零相依，待實際對接系統確定後按需實作 |
| **`Designed`** | 架構與資料模型設計已完成並落地於 `doc/`，待前置里程碑完成後排程實作 |
| **`Planned`** | 已納入中長期路線圖，待啟動前補齊細部設計 |
| **`Idea`** | 備選演進構想，依實際導入場景決定是否排期 |

---

## 1. 近期主線（P2 — 企業進階防護與外部系統整合）

| 編號 | 項目名稱 | 狀態 | 前置依賴 | 目標價值與交付重點 |
| :---: | :--- | :---: | :---: | :--- |
| **P2-9** | **L1 企業精準名單比對（EDM）** | `Done` | P1 完成 | 已實作 Guava `BloomFilter` + Salted SHA-256 + 選配精準雜湊確認、NFKC 正規化與智慧分詞（`BloomFilterEdmEngine` + `ExactDataMatcherAdapter`）。詳見 [exact-data-match-design.md](../02-architecture/exact-data-match-design.md)。 |
| **P2-10** | **外部 KMS / 加密委派整合** | `Deferred` | P1 完成 | 已保留 `ExternalDataProtectorPort` 契約、Fail-Closed 預設實作（HTTP 501）與完整設計書 [external-kms-delegation-design.md](../02-architecture/external-kms-delegation-design.md)；與後續 P3/P4 零相依，待實際對接之企業 KMS / Vault 規格確認後再接入。 |

---

## 2. P3 主線 — 規則動態化與資安治理閉環（零 AI、免發版維運）

| 編號 | 項目名稱 | 狀態 | 前置依賴 | 目標價值與設計參考 |
| :---: | :--- | :---: | :---: | :--- |
| **P3-11** (`BL-01`) | **可自訂正則規則庫與開放式驗證器（`PatternRuleEntity` + `PatternValidatorStrategy`）** | `Done` | P2-9 | 已實作 `dlp_pattern_rule`（含 `validator_config` JSON 與 12 條預載 `builtIn=true` 預設規則）、開放式 `PatternValidatorStrategy`（內建 `WEIGHTED_MODULO`、`MOD97_IBAN`、`CIDR_MATCH`、`SHANNON_ENTROPY`、`LUHN` 等 10 組並支援 Spring DI 外掛擴充）、RE2/J 預檢、無鎖熱重載與 `/api/v1/dlp/pattern-rules`（含 `/validators`）API。詳見 [custom-pattern-rule-design.md](../02-architecture/custom-pattern-rule-design.md)。 |
| **P3-12** (`BL-02`/`03`) | **策略規則覆寫生效與敏感詞典資料庫化** | `Done` | P3-11 | 1. 已將 `dlp_policy_rule` 策略級覆寫接入 L1 掃描管線（含策略快取與 `/api/v1/dlp/policies/{policyId}/rules` API）。<br>2. 已將敏感詞典升級為 DB 持久化（`dlp_dictionary_keyword`＋啟動冪等預載 10 內建詞）與 `AtomicReference` 無鎖 `Trie` 熱重載（`/api/v1/dlp/dictionary-keywords`）。詳見 [policy-override-and-dictionary-db-design.md](../02-architecture/policy-override-and-dictionary-db-design.md)。 |
| **P3-13** (`BL-06`) | **去敏稽核紀錄查詢與統計 API（`GET /api/v1/dlp/audits`）** | `Done` | P1 完成 | 已實作分頁複合檢索（`traceId`／策略／通道／處置動作／機敏分類／時間區間）、單筆詳情與去敏明細查詢（`/{inspectionId}`）及多維度統計摘要（`/statistics`），全程零明文保證。詳見 [audit-query-testing-guide.md](../04-testing/audit-query-testing-guide.md)。 |

---

## 3. P4 主線 — L2 本地端 AI 進階辨識（選配能力）

| 編號 | 項目名稱 | 狀態 | 前置依賴 | 目標價值與交付重點 |
| :---: | :--- | :---: | :---: | :--- |
| **P4-14** | **L2 本地 NER 實體辨識（ONNX + DJL）** | `Done` | P3 完成 | 已實作 JVM 內嵌 `OnnxNerDetectionEngine`、`BioTagDecoder`、`NerLabelConfigLoader`、`NerDetectorAdapter` 與 `DlpL2AiConfig` 條件式裝配（預設關閉、零外部中間件、支援 `FALLBACK_NOOP`/`FAIL_FAST`）。詳見 [l2-local-ai-detection-design.md](../02-architecture/l2-local-ai-detection-design.md) 與 [l2-ner-testing-guide.md](../04-testing/l2-ner-testing-guide.md)。 |
| **P4-15** | **L2 本地語意風險複檢（Ollama + `dlp.ai.enabled` 總開關）** | `Done` | P4-14 | 已實作 `dlp.ai.enabled` 總旗標、`OllamaSemanticReviewClient`、`SemanticReviewJsonCodec`、`SemanticReviewerAdapter`（防 Prompt Injection、逾時控制、`DEGRADE_SKIP`/`FAIL_CLOSED_BLOCK` 降級）與 Mock Ollama 整合測試。詳見 [l2-local-ai-detection-design.md](../02-architecture/l2-local-ai-detection-design.md) 與 [l2-semantic-testing-guide.md](../04-testing/l2-semantic-testing-guide.md)。 |

---

## 4. 延伸擴充與正式環境就緒（Future Backlog）

| 編號 | 項目名稱 | 狀態 | 前置依賴 | 目標價值與交付重點 |
| :---: | :--- | :---: | :---: | :--- |
| **BL-04** | **多國法規與多雲憑證規則包（含獨立驗證器定義表評估）** | `Planned` | P3-11 | 基於 `PatternRuleEntity` + 開放式 `PatternValidatorStrategy` 提供開箱選配規則包（美、日、歐、中、星、Azure、Slack、Stripe、Anthropic）；並於跨國驗證器大量共用時，評估抽離獨立 `dlp_pattern_validator` 驗證器定義表及擴充 `WEIGHTED_MODULO` 字母查表（`charMap` / `checkDigitAlphabet` / `sumProductDigits`）。 |
| **BL-05** | **開放式 `SensitivityType` 值物件演進（路徑 B）** | `Idea` | P3-11、BL-04 | 若跨國場景需要讓自訂區域類型直接成為策略 `enabledTypes` 一級分類，將 `SensitivityType` 由封閉 `enum` 演進為開放式 Value Object（保留內建常數）。 |
| **BL-07** | **正式關聯式資料庫與 Schema 版本遷移** | `Planned` | P3-12、BL-10 | 整合 Flyway（或 Liquibase）管理 `dlp_policy`、`dlp_policy_rule`、`dlp_pattern_rule`、`dlp_dictionary_keyword`、`dlp_edm_fingerprint`、`dlp_inspection_audit`、`dlp_inspection_finding` 7 張資料表 DDL 版本，提供 PostgreSQL / MySQL 正式環境 Profile。 |
| **BL-08** | **可觀測性指標（Micrometer / Prometheus）** | `Idea` | P2 完成 | 透過 Spring Boot Actuator 暴露掃描延遲（P50/P95/P99）、各偵測器命中數、處置動作分佈（`ALLOW/AUDIT/MASK/BLOCK`）與 ZIP Bomb 攔截計數指標。 |
| **BL-09** | **掃描件與圖片 OCR 文字擷取擴充** | `Idea` | P1-7 | 於 `TikaContentExtractionEngine` 選配整合本地 OCR（如 Tesseract），支援純圖片檔與掃描型 PDF 的文字辨識防外洩。 |
| **BL-10** | **EDM 企業精準名單指紋庫資料庫化與熱重載（`EdmFingerprintEntity`）** | `Done` | P2-9、P3-12 | 已實作 `dlp_edm_fingerprint` 充血實體（嚴守零明文僅存 64 碼 Salted SHA-256 指紋、鹽值不入庫、`allow-raw-import` 預設 `false` 安全防護與 `external_ref_id`／`masked_hint`）、`/api/v1/dlp/edm-fingerprints`（含 `/batch` 批次匯入）與 `AtomicReference` 無鎖 `BloomFilter` 熱重載，完成 L1 三大引擎 100% Function Configurable。詳見 [exact-data-match-design.md](../02-architecture/exact-data-match-design.md#9-延伸演進設計edm-指紋庫資料庫化與無鎖熱重載function-configurablebl-10)。 |
| **BL-11** | **EDM 熱重載交易一致性與輕量單欄投影優化（`AFTER_COMMIT`）** | `Planned` | BL-10 | 1. 將 `EdmFingerprintCommandService` 之 `reloaderPort.reload(...)` 改於 `@TransactionalEventListener(phase = AFTER_COMMIT)` 觸發，防止 DB 交易回滾時記憶體 `BloomFilter` 已切換為未提交之髒快照（並同步評估套用至正則規則與敏感詞典熱重載）。<br>2. 新增 `findAllEnabledHashes()` 單欄投影查詢，熱重載僅撈 `fingerprint_hash`，避免載入 `description`／`masked_hint`／`external_ref_id` 造成額外 DB I/O 與 GC 壓力。 |
| **BL-12** | **EDM 大規模名單與高頻寫入擴充（Debounce 非同步重載 ＋ Base/Delta 快照）** | `Idea` | BL-10、BL-11 | 1. 針對數十萬筆以上名單或高頻單筆寫入場景，將同步全量重建演進為 **Debounce 合併非同步重載**（寫入後標記 dirty，背景單執行緒定時合併並以分頁串流重建 `BloomFilter`，不阻塞管理端 API）。<br>2. 百萬筆以上評估導入 **Base Snapshot + Delta Set 增量補丁**與定期 Compaction 機制，使單筆新增可 $O(1)$ 即時生效而無須全表重掃。 |
| **BL-13** | **多節點叢集 L1 引擎快照同步（K8s 多 Pod 擴展）** | `Idea` | P3-12、BL-10 | 現行單節點透過 `AtomicReference` 無鎖熱重載即可即時生效；於多 Pod 水平擴展部署時，透過輕量事件廣播（Redis Pub/Sub／Kafka）或 DB 版本號（`MAX(updated_at)` / version）定時輪詢，通知叢集所有節點同步熱重載本地正則規則（RE2/J）、敏感詞典（Trie）與 EDM（`BloomFilter`）快照。 |
