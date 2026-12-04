# 計分階段三：上下文視窗加權與單筆分數封頂（Context Window Scoring）維護手冊

> **上級文件**：[純文字機敏資料掃描、計分與處置機制說明書](../text-inspection-mechanism-maintenance.md)  
> **階段定位**：解決「格式與檢核碼都合法，但單看數字本身無法斷定是否為真實敏感資訊」的語境判別問題，透過掃描命中區間周邊的關鍵詞決定是否拉高信心分數，並於本階段產出單筆最終分數與去敏證據片段。

---

## 1. 上下文視窗計算規則

### 1.1 視窗範圍公式
假設整段待檢文本長度為 $L$，本筆命中之字元區間為 `[start, end)`，視窗半徑固定為 **`32` 字元**：

$$\text{windowStart} = \max(0,\; \text{start} - 32)$$
$$\text{windowEnd} = \min(L,\; \text{end} + 32)$$

* **涵蓋內容**：命中起點之前最多 32 字元 + 命中本體 + 命中終點之後最多 32 字元。
* **邊界安全**：若命中位於句首或句尾，自動截斷至 `0` 或文本結尾 $L$，不會超出範圍。

### 1.2 關鍵字比對規則
1. **英文不分大小寫**：比對前將待檢視窗與關鍵字皆統一轉為小寫（例如 `Tax ID`、`TAX ID`、`tax id` 皆可命中）。
2. **中英文子字串比對**：只要視窗文字中包含清單中的**任一個**關鍵字即判定命中。
3. **不重複疊加**：即使視窗內同時出現多個關鍵字（例如同時出現「發票」與「統一編號」），上下文加分**僅計一次**，不重複累加。

---

## 2. 12 類機敏資料上下文關鍵字與加權維護表

| 機敏分類 | 上下文加分 | 現行上下文關鍵字清單 | 無上下文總分 | 有上下文總分 |
| :--- | :---: | :--- | :---: | :---: |
| `TW_NATIONAL_ID` | `+0.20` | `身分證`、`身分證字號`、`身份證`、`國民身分證`、`id`、`national id`、`roc id` | `0.80` | **`1.00`** |
| `TW_RESIDENT_CERTIFICATE` | `+0.20` | `居留證`、`統一證號`、`外僑`、`arc`、`resident` | `0.80` | **`1.00`** |
| `TW_UNIFIED_BUSINESS_NO` | `+0.35` | `統編`、`統一編號`、`營利事業`、`發票`、`tax id`、`ubn`、`gui` | `0.60` | **`0.95`** |
| `TW_MOBILE_PHONE` | `+0.25` | `手機`、`行動電話`、`電話`、`聯絡`、`mobile`、`phone`、`tel` | `0.70` | **`0.95`** |
| `TW_LANDLINE_PHONE` | `+0.30` | `市話`、`電話`、`分機`、`公司電話`、`tel`、`phone` | `0.55` | **`0.85`** |
| `CREDIT_CARD` | `+0.20` | `信用卡`、`卡號`、`刷卡`、`visa`、`mastercard`、`jcb`、`credit card`、`card` | `0.80` | **`1.00`** |
| `EMAIL` | `+0.20` | `信箱`、`電郵`、`電子郵件`、`email`、`e-mail`、`mail` | `0.70` | **`0.90`** |
| `INTERNAL_IP` | `+0.25` | `內網`、`伺服器`、`主機`、`位址`、`ip`、`host`、`server`、`internal` | `0.60` | **`0.85`** |
| `API_KEY` | `+0.10` | `api`、`key`、`token`、`secret`、`金鑰`、`密鑰`、`憑證` | `0.90` | **`1.00`** |
| `JWT_TOKEN` | `+0.10` | `jwt`、`bearer`、`authorization`、`token`、`權杖` | `0.90` | **`1.00`** |
| `PRIVATE_KEY` | `+0.00` | `private key`、`私鑰`、`pem` *(前兩段已達 1.00，不需額外加權)* | `1.00` | **`1.00`** |
| `CONNECTION_STRING` | `+0.15` | `datasource`、`jdbc`、`connection`、`連線字串`、`資料庫`、`password` | `0.85` | **`1.00`** |

---

## 3. 單筆分數封頂與精度處理

三段分數加總後須經過以下兩項收斂處理，才成為該筆命中的最終信心分數：

$$\text{最終單筆分數} = \min\!\Big(1.0,\; \text{round}_3(\text{基礎分} + \text{校驗加分} + \text{上下文加分})\Big)$$

1. **小數點後三位四捨五入（`round_3`）**：避免浮點運算出現如 `0.4 + 0.4 + 0.2 = 1.0000000000000002` 或 `0.3 + 0.3 + 0.1 = 0.6999999999999999` 導致在門檻邊界（如 `>= 0.70`）產生誤判。
2. **上限封頂 `1.0`**：即使未來調高三段加權使加總超過 `1.0`，最終信心分數仍固定封頂為 `1.0`。

### 本階段同步完成：單筆去敏證據產出
每筆命中的分數定案當下，系統會立即將原始命中字串轉為不可逆去敏片段，格式為 **`<分類代碼>:<去敏片段>`**：
* **`PRIVATE_KEY`、`CONNECTION_STRING`**（極高風險）：採全遮蔽，例如 `PRIVATE_KEY:[REDACTED]`。
* **其餘分類**：採部分遮罩，例如 `TW_NATIONAL_ID:A12****789`、`TW_UNIFIED_BUSINESS_NO:245**806`。

---

## 4. 上下文視窗實際運作案例

| 原文 | 命中區間與視窗檢查結果 | 分數變化 |
| :--- | :--- | :--- |
| `"人員編號 A123456789 已核發通行證"` | 視窗涵蓋全句，僅有「人員編號」，未命中身分證關鍵字 | `0.40 + 0.40 + 0.00 = 0.80` |
| `"客戶身分證字號：A123456789，請核對"` | 視窗命中 `"身分證字號"` | `0.40 + 0.40 + 0.20 = 1.00` |
| `"發票資訊如下...(中間相隔 50 個字)...單號 24536806"` | 「發票」距離命中起點超過 32 字元，**不落於視窗內** | `0.30 + 0.30 + 0.00 = 0.60` |
| `"統一編號請填 24536806 以利報帳"` | 「統一編號」位於命中起點前 6 字元內，命中視窗 | `0.30 + 0.30 + 0.35 = 0.95` |

---

## 5. 對應程式碼實作

### 5.1 原始碼位置對照

| 職責 | 原始碼檔案 | 行號範圍 |
| :--- | :--- | :---: |
| 上下文視窗半徑常數（`32` 字元） | [Re2jPatternDetectionEngine.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/Re2jPatternDetectionEngine.java) | `L42` |
| 第三段視窗判定、分數封頂與命中物件封裝 | [Re2jPatternDetectionEngine.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/Re2jPatternDetectionEngine.java) | `L116-L130` |
| 三段計分四捨五入與 `1.0` 封頂（`calculateScore`） | [Re2jPatternDetectionEngine.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/Re2jPatternDetectionEngine.java) | `L143-L153` |
| ±32 字元視窗截取與關鍵字比對（`hasContextKeyword`） | [Re2jPatternDetectionEngine.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/Re2jPatternDetectionEngine.java) | `L164-L177` |
| 單筆命中即時去敏證據組裝（`buildMaskedSnippet`） | [Re2jPatternDetectionEngine.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/Re2jPatternDetectionEngine.java) | `L188-L193` |
| 信心分數 `[0.0, 1.0]` 值物件不變量驗證 | [ConfidenceScore.java](../../../src/main/java/com/dlp/application/shared/vo/ConfidenceScore.java) | `L11-L24` |

### 5.2 上下文視窗比對、分數封頂與去敏片段產出（`Re2jPatternDetectionEngine.java`）

```java
// 視窗半徑常數（L42）
private static final int CONTEXT_WINDOW_RADIUS = 32;

// 掃描迴圈內的第三段整合呼叫（L116-L129）
boolean contextMatched = hasContextKeyword(lowerContent, start, end, spec.contextKeywords());

double totalScore = calculateScore(spec, validationPassed, contextMatched);
String maskedSnippet = buildMaskedSnippet(spec.sensitivityType(), matchedText);

findings.add(new DetectionFindingGottenResult(
    spec.sensitivityType(),
    new TextSpan(start, end),
    new ConfidenceScore(totalScore),
    DETECTOR_NAME,
    maskedSnippet
));

// 三段式評分計算：取小數點後三位並封頂 1.0（L143-L153）
private double calculateScore(PatternRuleSpec spec, boolean validationPassed, boolean contextMatched) {
    double score = spec.baseScore();
    if (validationPassed) {
        score += spec.validationBoostScore();
    }
    if (contextMatched) {
        score += spec.contextBoostScore();
    }
    // 以四捨五入消除浮點數二進位誤差（如 0.4 + 0.4 + 0.2 = 1.0000000000000002）並封頂於 1.0
    return Math.min(1.0, Math.round(score * 1000.0) / 1000.0);
}

// 截取 [max(0, start - 32), min(L, end + 32)) 視窗並不分大小寫比對關鍵字（L164-L177）
private boolean hasContextKeyword(String lowerContent, int start, int end, List<String> keywords) {
    if (keywords == null || keywords.isEmpty()) {
        return false;
    }
    int windowStart = Math.max(0, start - CONTEXT_WINDOW_RADIUS);
    int windowEnd = Math.min(lowerContent.length(), end + CONTEXT_WINDOW_RADIUS);
    String window = lowerContent.substring(windowStart, windowEnd);
    for (String keyword : keywords) {
        if (window.contains(keyword.toLowerCase(Locale.ROOT))) {
            return true;
        }
    }
    return false;
}

// 即時產出不含明文之安全證據片段（L188-L193）
private String buildMaskedSnippet(SensitivityType type, String matchedText) {
    MaskingMode mode = (type == SensitivityType.PRIVATE_KEY || type == SensitivityType.CONNECTION_STRING)
        ? MaskingMode.FULL_REDACT
        : MaskingMode.PARTIAL_MASK;
    return type.name() + ":" + dataMaskingEngine.maskSegment(matchedText, mode);
}
```

### 5.3 信心分數值物件不變量守衛（`ConfidenceScore.java:L11-L24`）

```java
public record ConfidenceScore(double value) {

    public ConfidenceScore {
        if (Double.isNaN(value) || value < 0.0 || value > 1.0) {
            throw new IllegalArgumentException("ConfidenceScore must be between 0.0 and 1.0");
        }
    }
}
```

---

## 6. 上下文維護與誤報調校指南

1. **慎用過短的英文關鍵字**：
   * 像 `"id"`、`"ip"`、`"key"` 這類 2–3 字母短詞，因採子字串比對，容易在英文單字中被附帶命中（例如 `"valid"` 包含 `"id"`、`"skip"` 包含 `"ip"`、`"monkey"` 包含 `"key"`）。
   * 若英文文本量大的業務線發現某規則頻繁因短詞誤加權，建議將該業務線的關鍵字改為較具體詞彙（例如將 `"id"` 調整為 `"national id"`、`"id number"`、`"身分證"`）。
2. **繁簡／異體字覆蓋**：
   * 台灣日常文書常混寫「身分證」與「身份證」，維護中文關鍵字時應同步收錄常見異體字與部門慣用簡稱（如「統編」與「統一編號」）。
3. **視窗半徑權衡（現行 32 字元）**：
   * **縮小視窗（如 16 字元）**：僅認列緊貼數字旁的標籤（如 `統編: 24536806`），誤報更低，但表格型排版（欄位標題離數值較遠）可能漏加權。
   * **擴大視窗（如 64 字元）**：適合長句或表單段落，但同一段落中不相關的字詞更容易互相干擾。
