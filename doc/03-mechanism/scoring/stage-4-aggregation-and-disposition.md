# 計分階段四：風險彙整、四段門檻決策與處置規則（Aggregation & Disposition）維護手冊

> **上級文件**：[純文字機敏資料掃描、計分與處置機制說明書](../text-inspection-mechanism-maintenance.md)  
> **階段定位**：當第一層（及選配第二層）所有偵測器都產出各自命中結果後，本階段負責過濾雜訊、彙整整體風險分數、套用策略三段門檻決定最終處置動作，並執行對應的遮罩／阻斷／去敏稽核行為。

---

## 1. 四步彙整與決策規則

### 步驟 1：告警門檻雜訊過濾
* 僅保留 **`單筆信心分數 >= auditThreshold`** 的命中項目作為「有效命中（Actionable Findings）」。
* 低於 `auditThreshold` 的低信心候選項目會被捨棄，不計入最終命中清單、不遮罩也不落稽核表。

### 步驟 2：穩定排序規則
所有有效命中項目依以下順序排列，確保回應明細與遮罩順序具確定性：
1. **主排序**：依命中起點 `startIndex` 由小到大（由文本開頭到結尾）。
2. **次排序**：若多條規則命中相同起點，依單筆信心分數由高到低排列。

### 步驟 3：整體風險定級——最高風險代表原則（Max Aggregation）與聯集保留
* 整份文本的整體風險分數取所有偵測引擎（包含 L1 結構化規則 RE2/J、L1 敏感詞典 Aho-Corasick、以及選配 L2）所有有效命中中之**最大值**：

$$\text{highestScore} = \begin{cases} 0.0 & \text{若有效命中筆數為 } 0 \\ \max(\text{所有有效命中之單筆分數}) & \text{若有效命中筆數} \ge 1 \end{cases}$$

* **決策擇高、明細取聯集（不丟棄低分命中）**：
  * **整體處置動作**依全場最高分 `highestScore` 決定；
  * **命中明細（`findings`）、去敏遮罩區間與稽核表落盤**則保留所有引擎產出且 `>= auditThreshold` 的**聯集**，不會因某引擎分數較高就捨棄其他引擎抓到的有效命中（重疊區間於遮罩前自動合併）。
* **為何採用「最大值」而非「平均」或「加總」？**
  * 若採平均：攻擊者在 1 把高風險私鑰（`1.00`）旁塞入大量低分誤報字詞，就能把平均分拉低繞過阻斷。
  * 若採加總：一段含 3 筆無上下文普通統編的報表（`0.60 × 3`）會輕易衝破阻斷線造成業務誤殺。
  * 採最大值能確保**「只要整段內容存在任何一處高確信外洩，即依最高風險防護」**，同時不會因筆數多而失真。

### 步驟 4：四段門檻邊界判定（嚴格開閉區間）
每一套策略的三段門檻強制滿足遞增不變條件：`0.0 <= auditThreshold <= maskThreshold <= blockThreshold <= 1.0`。判定優先序由高風險往低風險檢查：

| 判定條件（區間） | 最終處置動作 | 文本輸出（`processedContent`） | 寫入稽核表 |
| :--- | :--- | :--- | :---: |
| `highestScore < auditThreshold` | **`ALLOW`（放行）** | 原文完整保留 | ❌ 不寫入 |
| `highestScore >= blockThreshold` | **`BLOCK`（阻斷）** | **`null`**（拒絕放行明文） | ✅ 寫入主表與全部有效明細 |
| `maskThreshold <= highestScore < blockThreshold` | 策略預設為 `DELEGATE_ENCRYPT` → **`DELEGATE_ENCRYPT`**<br>其餘 → **`MASK`** | 委派外部加密替換後文本，或<br>依策略遮罩模式去敏後文本 | ✅ 寫入主表與全部有效明細 |
| `auditThreshold <= highestScore < maskThreshold` | **`AUDIT`（僅告警）** | 原文完整保留 | ✅ 寫入主表與全部有效明細 |

> **門檻重合時的優先權**：若某套策略故意將 `maskThreshold == blockThreshold`（例如皆設為 `0.85`），因判定順序優先檢查 `>= blockThreshold`，分數剛好等於 `0.85` 時會直接進入 **`BLOCK`**（採較嚴格保護原則）。

---

## 2. 進階辨識（L2）短路原則

當呼叫端開啟進階語意／非結構化辨識（如人名、地址、合約語意）時，於第一層完成後會先計算「初步最高分（`preliminaryMax`）」：
* 若 **`preliminaryMax >= blockThreshold`**：表示光靠第一層就已確定必須阻斷，系統**直接短路跳過第二層 AI 辨識**，節省推論延遲與運算成本。
* 若 **`preliminaryMax < blockThreshold`**：才進入第二層補充辨識，最後將兩層結果一併送入上述四步彙整。

---

## 3. 多命中混合情境演算範例

假設套用預設策略 `policy-default-tw`（門檻 `0.40 / 0.70 / 0.90`，遮罩模式 `PARTIAL_MASK`），待檢文本同時包含兩筆不同風險等級的資料：
> `"單據 24536806，聯絡人 A123456789 已確認"`

1. **單筆評分結果**：
   * 命中 1：`24536806`（`TW_UNIFIED_BUSINESS_NO`，無上下文）→ 分數 **`0.60`**
   * 命中 2：`A123456789`（`TW_NATIONAL_ID`，無上下文）→ 分數 **`0.80`**
2. **過濾與彙整**：
   * 兩筆皆 `>= 0.40 (auditThreshold)`，全數保留為有效命中。
   * `highestScore = max(0.60, 0.80) = 0.80`。
3. **門檻判定**：`0.70 <= 0.80 < 0.90` → 整體處置為 **`MASK`**。
4. **遮罩與稽核結果**：
   * 兩筆有效命中區間都會一併遮罩 → 輸出 `"單據 245**806，聯絡人 A12****789 已確認"`。
   * 稽核主表寫入 1 筆（`action = MASK`、`highestScore = 0.80`、`findingCount = 2`）；明細表寫入 2 筆各自對應之去敏片段。

### 跨引擎混合情境（RE2/J 結構化規則 + Aho-Corasick 敏感詞典）
假設策略門檻同樣為 `0.40 / 0.70 / 0.90`，且同時啟用 `TW_UNIFIED_BUSINESS_NO` 與 `CUSTOM_KEYWORD`，待檢文本為：
> `"單據 24536806 屬極機密資料"`

1. **各引擎獨立計分並匯流**：
   * RE2/J 命中 `24536806`（`TW_UNIFIED_BUSINESS_NO`，`detector = pattern-re2j`）→ **`0.60`**
   * Aho-Corasick 命中 `極機密`（`CUSTOM_KEYWORD`，`detector = dictionary-aho-corasick`）→ **`0.95`**
2. **決策擇最高、明細全保留**：
   * 兩筆皆 `>= 0.40`，全數保留於 `findings`。
   * `highestScore = max(0.60, 0.95) = 0.95 >= 0.90` → 整體處置升級為 **`BLOCK`**（`processedContent = null`）。
   * 稽核主表記錄 `action = BLOCK`、`highestScore = 0.95`、`findingCount = 2`，明細表分別保存兩筆來自不同偵測器的去敏證據。

---

## 4. 三套系統預載策略行為對照矩陣（速查表）

下表列出 12 種結構化機敏資料在「**無上下文 / 有上下文**」兩種情況下，套用系統預載 3 套策略後的實際處置動作，供維運與驗收快速核對：

| 機敏分類 | 無上下文分數 / 有上下文分數 | `policy-default-tw`<br>(`0.40 / 0.70 / 0.90` 部分遮罩) | `policy-ai-strict`<br>(`0.30 / 0.50 / 0.75` 全遮蔽) | `policy-internal-audit`<br>(`0.40 / 0.85 / 1.00` 單向雜湊) |
| :--- | :---: | :---: | :---: | :---: |
| `TW_NATIONAL_ID` | `0.80` / `1.00` | `MASK` / `BLOCK` | `BLOCK` / `BLOCK` | `AUDIT` / `BLOCK` |
| `TW_RESIDENT_CERTIFICATE` | `0.80` / `1.00` | `MASK` / `BLOCK` | `BLOCK` / `BLOCK` | *(未啟用)* `ALLOW` |
| `TW_UNIFIED_BUSINESS_NO` | `0.60` / `0.95` | `AUDIT` / `BLOCK` | `MASK` / `BLOCK` | `AUDIT` / `MASK` |
| `TW_MOBILE_PHONE` | `0.70` / `0.95` | `MASK` / `BLOCK` | `MASK` / `BLOCK` | `AUDIT` / `MASK` |
| `TW_LANDLINE_PHONE` | `0.55` / `0.85` | `AUDIT` / `MASK` | *(未啟用)* `ALLOW` | *(未啟用)* `ALLOW` |
| `CREDIT_CARD` | `0.80` / `1.00` | `MASK` / `BLOCK` | `BLOCK` / `BLOCK` | `AUDIT` / `BLOCK` |
| `EMAIL` | `0.70` / `0.90` | `MASK` / `BLOCK` | `MASK` / `BLOCK` | `AUDIT` / `MASK` |
| `INTERNAL_IP` | `0.60` / `0.85` | `AUDIT` / `MASK` | `MASK` / `BLOCK` | *(未啟用)* `ALLOW` |
| `API_KEY` | `0.90` / `1.00` | `BLOCK` / `BLOCK` | `BLOCK` / `BLOCK` | `MASK` / `BLOCK` |
| `JWT_TOKEN` | `0.90` / `1.00` | `BLOCK` / `BLOCK` | `BLOCK` / `BLOCK` | *(未啟用)* `ALLOW` |
| `PRIVATE_KEY` | `1.00` / `1.00` | `BLOCK` / `BLOCK` | `BLOCK` / `BLOCK` | *(未啟用)* `ALLOW` |
| `CONNECTION_STRING` | `0.85` / `1.00` | `MASK` / `BLOCK` | `BLOCK` / `BLOCK` | *(未啟用)* `ALLOW` |

---

## 5. 對應程式碼實作

### 5.1 原始碼位置對照

| 職責 | 原始碼檔案 | 行號範圍 |
| :--- | :--- | :---: |
| 三段遞增門檻不變量守衛（`audit <= mask <= block`） | [RiskThreshold.java](../../../src/main/java/com/dlp/application/shared/vo/RiskThreshold.java) | `L13-L40` |
| 雜訊過濾、穩定排序、最大值彙整與非放行稽核落盤 | [InspectTextCommandService.java](../../../src/main/java/com/dlp/application/service/InspectTextCommandService.java) | `L248-L291` |
| 分層偵測（RE2/J + Aho-Corasick 匯流）與 L2 效能短路 | [InspectTextCommandService.java](../../../src/main/java/com/dlp/application/service/InspectTextCommandService.java) | `L306-L344` |
| 四段區間決策（`decideDisposition`）與處置執行（`applyDisposition`） | [InspectTextCommandService.java](../../../src/main/java/com/dlp/application/service/InspectTextCommandService.java) | `L362-L408` |
| 多筆重疊區間合併與三種無金鑰不可逆遮罩模式 | [DataMaskingEngine.java](../../../src/main/java/com/dlp/infrastructure/engine/masking/DataMaskingEngine.java) | `L35-L153` |
| 預設策略 `policy-default-tw` 門檻初始化 | [DlpDefaultPolicyConfig.java](../../../src/main/java/com/dlp/config/config/DlpDefaultPolicyConfig.java) | `L56-L70` |
| 示範策略 `policy-ai-strict`、`policy-internal-audit` 門檻初始化 | [DlpSampleDataInitializer.java](../../../src/main/java/com/dlp/config/init/DlpSampleDataInitializer.java) | `L73-L132` |

### 5.2 雜訊過濾、排序、最大值彙整與稽核落盤（`InspectTextCommandService.java:L248-L282`）

```java
// 3. 執行分層偵測管線（L1 確定性偵測 -> 視條件進入 L2 本地 AI 辨識）
List<DetectionFindingGottenResult> allFindings = runLayeredDetection(content, policy, command.enableL2AiCheck());
RiskThreshold threshold = policy.riskThreshold();

// 4. 過濾未達告警門檻之低風險候選項目，並依文本出現位置與信心分數降冪排序
List<DetectionFindingGottenResult> actionableFindings = allFindings.stream()
    .filter(finding -> finding.score().value() >= threshold.auditThreshold())
    .sorted(Comparator.comparingInt((DetectionFindingGottenResult f) -> f.span().startIndex())
        .thenComparing(Comparator.comparingDouble((DetectionFindingGottenResult f) -> f.score().value()).reversed()))
    .toList();

double highestScore = actionableFindings.stream()
    .mapToDouble(f -> f.score().value())
    .max()
    .orElse(0.0);

// 5. 依據最高風險分數決定處置動作，並產出對應之處置後文字內容
DispositionAction action = decideDisposition(policy, highestScore);
String processedContent = applyDisposition(action, content, actionableFindings, policy, command.traceId());

// 6. 針對所有非放行事件寫入去敏稽核紀錄（放行事件不落盤，避免製造稽核噪音）
if (action != DispositionAction.ALLOW) {
    auditRecorderPort.record(inspectionDtoAssembler.toAuditCommand(
        inspectionId, command.traceId(), policy.policyId(), channel,
        TEXT_PLAIN_MIME, action, highestScore, actionableFindings, now
    ));
}
```

### 5.3 L1 跨引擎匯流與 L2 效能短路原則（`InspectTextCommandService.java:L313-L343`）

```java
// L1：毫秒級確定性偵測（RE2/J 規則校驗、Aho-Corasick 敏感詞典、Guava EDM 精準名單）
List<DetectionFindingGottenResult> findings = new ArrayList<>(safeList(patternDetectorPort.detect(content, enabledTypes)));
if (enabledTypes.contains(SensitivityType.CUSTOM_KEYWORD)) {
    findings.addAll(safeList(dictionaryDetectorPort.detect(content)));
}
if (enabledTypes.contains(SensitivityType.EXACT_DATA_MATCH)) {
    findings.addAll(safeList(exactDataMatcherPort.detect(content)));
}

double preliminaryMax = findings.stream()
    .mapToDouble(f -> f.score().value())
    .max()
    .orElse(0.0);

// L2：若 L1 已達阻斷門檻則直接短路略過 AI 推論，以降低整體延遲與資源耗用
if (enableL2AiCheck && preliminaryMax < policy.riskThreshold().blockThreshold()) {
    Set<SensitivityType> enabledNerTypes = EnumSet.noneOf(SensitivityType.class);
    for (SensitivityType nerType : NER_TYPES) {
        if (enabledTypes.contains(nerType)) {
            enabledNerTypes.add(nerType);
        }
    }
    if (!enabledNerTypes.isEmpty()) {
        findings.addAll(safeList(nerDetectorPort.detect(content, enabledNerTypes)));
    }
    if (enabledTypes.contains(SensitivityType.SEMANTIC_CONFIDENTIAL)) {
        findings.addAll(safeList(semanticReviewerPort.review(content, List.copyOf(findings))));
    }
}
```

### 5.4 四段門檻決策與處置執行（`InspectTextCommandService.java:L362-L408`）

```java
private DispositionAction decideDisposition(PolicyGottenResult policy, double highestScore) {
    RiskThreshold threshold = policy.riskThreshold();
    if (highestScore < threshold.auditThreshold()) {
        return DispositionAction.ALLOW;
    }
    if (highestScore >= threshold.blockThreshold()) {
        return DispositionAction.BLOCK;
    }
    if (highestScore >= threshold.maskThreshold()) {
        return policy.defaultAction() == DispositionAction.DELEGATE_ENCRYPT
            ? DispositionAction.DELEGATE_ENCRYPT
            : DispositionAction.MASK;
    }
    return DispositionAction.AUDIT;
}

private String applyDisposition(
    DispositionAction action,
    String content,
    List<DetectionFindingGottenResult> findings,
    PolicyGottenResult policy,
    String traceId
) {
    return switch (action) {
        case ALLOW, AUDIT -> content;
        case MASK -> dataMaskerPort.mask(content, findings, policy.maskingMode());
        case DELEGATE_ENCRYPT -> {
            ProtectionGottenResult result = externalDataProtectorPort.protect(content, findings, traceId);
            yield result.protectedContent();
        }
        case BLOCK -> null;
    };
}
```

### 5.5 三段門檻遞增守衛與無金鑰去敏遮罩（`RiskThreshold.java`、`DataMaskingEngine.java`）

```java
// RiskThreshold.java:L13-L35 — 強制保證 0.0 <= auditThreshold <= maskThreshold <= blockThreshold <= 1.0
public record RiskThreshold(
        double auditThreshold,
        double maskThreshold,
        double blockThreshold
) {
    public RiskThreshold {
        if (!isValidScore(auditThreshold) || !isValidScore(maskThreshold) || !isValidScore(blockThreshold)) {
            throw new IllegalArgumentException("All thresholds must be between 0.0 and 1.0");
        }
        if (auditThreshold > maskThreshold || maskThreshold > blockThreshold) {
            throw new IllegalArgumentException(
                    "Thresholds must satisfy auditThreshold <= maskThreshold <= blockThreshold");
        }
    }
}
```

```java
// DataMaskingEngine.java:L35-L79 — 合併重疊區間並依 MaskingMode 執行不可逆替換
public String applyMask(String originalContent, List<TextSpan> spans, MaskingMode maskingMode) {
    Objects.requireNonNull(maskingMode, "maskingMode must not be null");
    if (originalContent == null || originalContent.isEmpty() || spans == null || spans.isEmpty()) {
        return originalContent;
    }
    List<TextSpan> merged = mergeSpans(spans, originalContent.length());
    if (merged.isEmpty()) {
        return originalContent;
    }
    StringBuilder result = new StringBuilder(originalContent.length());
    int cursor = 0;
    for (TextSpan span : merged) {
        if (span.startIndex() > cursor) {
            result.append(originalContent, cursor, span.startIndex());
        }
        String secretSegment = originalContent.substring(span.startIndex(), span.endIndex());
        result.append(maskSegment(secretSegment, maskingMode));
        cursor = span.endIndex();
    }
    if (cursor < originalContent.length()) {
        result.append(originalContent, cursor, originalContent.length());
    }
    return result.toString();
}

public String maskSegment(String rawSegment, MaskingMode maskingMode) {
    Objects.requireNonNull(maskingMode, "maskingMode must not be null");
    if (rawSegment == null || rawSegment.isEmpty()) {
        return REDACTED_TOKEN;
    }
    return switch (maskingMode) {
        case PARTIAL_MASK -> partialMask(rawSegment);
        case FULL_REDACT -> REDACTED_TOKEN;
        case ONE_WAY_HASH -> oneWayHash(rawSegment);
    };
}
```

---

## 6. 策略門檻調校維護原則

1. **僅想記錄告警、絕不阻斷業務**：將 `blockThreshold` 設為 `1.0` 且 `maskThreshold` 設為 `1.0`（或高於常見命中分數），即可讓系統處於「純觀測稽核模式」。
2. **只遮罩不阻斷（例如客服即時聊天室）**：將 `maskThreshold` 設為 `0.65`～`0.70`，`blockThreshold` 設為 `1.0`（除滿分極高風險外其餘一律自動打碼放行）。
3. **零容忍防外洩（例如外部 AI 提示詞閘道）**：將 `blockThreshold` 壓低至 `0.75`，使合法身分證（`0.80`）、信用卡（`0.80`）與 API Key（`0.90`）即使缺乏上下文詞彙也會立即阻斷。
4. **啟用外部加密委派（`DELEGATE_ENCRYPT`）前確認**：須先確認目標環境已完成外部 KMS／加密服務對接；否則落入 `[maskThreshold, blockThreshold)` 區間時系統會基於安全採 Fail-Closed 拒絕放行明文。
