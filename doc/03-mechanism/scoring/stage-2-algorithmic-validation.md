# 計分階段二：確定性演算法校驗與資訊熵過濾（Algorithmic Validation）維護手冊

> **上級文件**：[純文字機敏資料掃描、計分與處置機制說明書](../text-inspection-mechanism-maintenance.md)  
> **階段定位**：三段式防誤報評分的**「一票否決」防線**。所有通過第一階段格式初篩的候選字串，必須通過本階段的數學檢核碼、網段合法性或資訊熵門檻；**驗證失敗直接淘汰不計分，驗證通過則加上校驗加分**。

---

## 1. 階段運作邏輯

```mermaid
flowchart LR
    A["第一階段候選字串 (已得基礎分)"] --> B{"是否具備確定性校驗規則?"}
    B -- "有 (檢核碼 / 網段 / 資訊熵)" --> C{"演算法驗證通過?"}
    C -- "否 (假號碼 / 公網 IP / 低熵假金鑰)" --> D["直接淘汰 (不進入第三階段、不計分)"]
    C -- "是" --> E["加上校驗加分，進入第三階段上下文分析"]
    B -- "無 (格式即具高辨識度)" --> E
```

---

## 2. 六大確定性校驗演算法詳解與手算範例

### 2.1 台灣國民身分證字號（校驗加分：`+0.40`）
* **適用對象**：`TW_NATIONAL_ID`（10 碼：`1 碼英文字母 + 性別碼 1/2 + 8 碼數字`）。
* **首碼英文字母對應縣市數值表**（請注意 `I=34`、`O=35`、`W=32`、`Z=33` 非按字母順序）：

| 字母 | A | B | C | D | E | F | G | H | I | J | K | L | M |
| :---: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: |
| **代碼** | 10 | 11 | 12 | 13 | 14 | 15 | 16 | 17 | **34** | 18 | 19 | 20 | 21 |

| 字母 | N | O | P | Q | R | S | T | U | V | W | X | Y | Z |
| :---: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: |
| **代碼** | 22 | **35** | 23 | 24 | 25 | 26 | 27 | 28 | 29 | **32** | 30 | 31 | **33** |

* **驗算公式**：將首碼兩位數（十位 $d_0$、個位 $d_1$）與後 9 碼數字展開為 11 位，依權重 `[1, 9, 8, 7, 6, 5, 4, 3, 2, 1, 1]` 乘積加總，須滿足 $\text{Sum} \bmod 10 = 0$。
* **手算對照**：
  * **正例 `A123456789`**：`A=10 (1,0)` → `1×1 + 0×9 + 1×8 + 2×7 + 3×6 + 4×5 + 5×4 + 6×3 + 7×2 + 8×1 + 9×1 = 130` → `130 % 10 = 0` ✅ 通過（累計 `0.80`）。
  * **反例 `A123456788`**：總和 `129` → `129 % 10 = 9 ≠ 0` ❌ 直接淘汰。

---

### 2.2 台灣新／舊式居留證（校驗加分：`+0.40`）
* **適用對象**：`TW_RESIDENT_CERTIFICATE`（10 碼）。
* **第二碼轉換規則**：
  * **新式居留證（2021 年起）**：第二碼為 `8`（男）或 `9`（女），直接以該數字參與 11 位加權計算。
  * **舊式居留證**：第二碼為英文字母 `A`、`B`、`C`、`D`，先查上表取得縣市代碼，再取其**個位數**（`A→0`、`B→1`、`C→2`、`D→3`）參與加權計算。
* **手算對照**：
  * **新制正例 `A800000014`**：`A=10 (1,0)`、第二碼 `8` → `1×1 + 0×9 + 8×8 + 0 + 0 + 0 + 0 + 0 + 0 + 1×1 + 4×1 = 70` → `70 % 10 = 0` ✅ 通過。

---

### 2.3 台灣公司統一編號——財政部 2023 新制（校驗加分：`+0.30`）
* **適用對象**：`TW_UNIFIED_BUSINESS_NO`（8 碼純數字）。
* **驗算步驟**：
  1. 先排除無效全零字串 `00000000`。
  2. 8 碼數字依序乘以邏輯乘數 **`[1, 2, 1, 2, 1, 2, 4, 1]`**。
  3. 每一項乘積若大於等於 10，拆成**十位數＋個位數**（例如 `16 → 1 + 6 = 7`、`28 → 2 + 8 = 10`）後加總得 `Sum`。
  4. **2023 年新制判定**：滿足 `Sum % 5 == 0` 即合法；若不滿足，當**第 7 碼為 `7`**（索引 6）且 `(Sum + 1) % 5 == 0` 亦合法。
     * *維護備註*：2023 年 4 月前舊制為除以 `10` 整除；新制改為除以 `5` 整除已完全涵蓋舊制所有合法統編，故只需維護一套除以 `5` 規則即可。
* **手算對照**：
  * **正例 `24536806`**：乘積 `2, 8, 5, 6, 6, 16(→7), 0, 6` → `Sum = 40` → `40 % 5 = 0` ✅ 通過。
  * **第 7 碼為 7 特例 `10458574`**：乘積 `1, 0, 4, 10(→1), 8, 10(→1), 28(→10), 4` → `Sum = 29`（`29 % 5 = 4`），但第 7 碼為 `7` 且 `(29 + 1) % 5 = 0` ✅ 通過。
  * **反例 `12345678`**：乘積 `1, 4, 3, 8, 5, 12(→3), 28(→10), 8` → `Sum = 42`（`42 % 5 = 2`，`43 % 5 = 3`）❌ 淘汰。

---

### 2.4 信用卡號 Luhn 演算法（校驗加分：`+0.40`）
* **適用對象**：`CREDIT_CARD`。
* **驗算步驟**：
  1. 移除所有連字號 `-` 與空白字元，確認純數字長度介於 **13 ～ 19 碼**。
  2. 檢查是否所有數字皆相同（例如 `0000-0000-0000-0000`），若是直接排除。
  3. 由最右側數字（第 1 位）往左遍歷：奇數位保留原值，偶數位乘以 `2`（若結果大於 `9` 則減 `9`），全部加總得 `Sum`。
  4. 須滿足 `Sum % 10 == 0`。
* **手算對照**：
  * **正例 `4532-0151-1283-0366`**：展開計算總和 `Sum = 50` → `50 % 10 = 0` ✅ 通過。
  * **反例 `4532-0151-1283-0365`**：末碼少 1，總和 `49` → `49 % 10 = 9 ≠ 0` ❌ 淘汰。

---

### 2.5 內部私有 IPv4 網段驗證（校驗加分：`+0.25`）
* **適用對象**：`INTERNAL_IP`。
* **驗算步驟**：
  1. 確認四段數值皆介於 `0` ～ `255`（淘汰如 `999.1.2.3` 之非法位址）。
  2. 僅通過下列 RFC 1918 私有網段與本機迴路位址，其餘公開網際網路 IP 一律淘汰：

| 允許網段 | 範圍起訖 | 典型用途 |
| :--- | :--- | :--- |
| `10.0.0.0/8` | `10.0.0.0` ～ `10.255.255.255` | 企業大型內網、雲端 VPC |
| `172.16.0.0/12` | `172.16.0.0` ～ `172.31.255.255` | 容器網路、中大型內網 |
| `192.168.0.0/16` | `192.168.0.0` ～ `192.168.255.255` | 辦公室區網、內網設備 |
| `127.0.0.0/8` | `127.0.0.0` ～ `127.255.255.255` | 本機服務迴路位址 |

---

### 2.6 憑證 Shannon Entropy 資訊熵過濾（API Key `+0.40` / JWT `+0.35`）
* **適用對象**：`API_KEY`（門檻 `>= 3.2`）、`JWT_TOKEN`（門檻 `>= 3.5`）。
* **設計背景**：開發文件、單元測試或教學範例中常出現符合前綴格式的假金鑰（例如 `sk-aaaaaaaaaaaaaaaaaaaaaaaaaa`、`sk-12345678901234567890`），若不檢核隨機度會產生大量誤報。
* **計算公式**（單位：`bits/char`，其中 $p_i$ 為字元 $i$ 在字串中出現的比例）：

$$H = -\sum_{i} p_i \log_2(p_i)$$

* **實測對照**：
  * **高熵真實風格金鑰** `sk-proj9X4kL2mN8pQ1rS7tV3wZ6yB0cD5fG`：字元種類豐富分散 → $H \approx 4.95 \ge 3.2$ ✅ 通過。
  * **低熵重複假金鑰** `sk-aaaaaaaaaaaaaaaaaaaaaaaaaa`：幾乎全為字元 `a` → $H \approx 0.65 < 3.2$ ❌ 直接淘汰。

---

## 3. 無數學檢核碼之分類處理說明

下列 5 類資料本身不存在公開檢核碼公式，因此通過第一階段格式比對後直接進入加分（不再淘汰），並改靠**基礎分與第三階段上下文加權**控制誤報：

| 機敏分類 | 校驗加分 | 誤報控制重點 |
| :--- | :---: | :--- |
| `TW_MOBILE_PHONE` | `+0.20` | 格式已限定 `09xx` / `+886-9xx` 10 碼結構，誤報率低 |
| `TW_LANDLINE_PHONE` | `+0.15` | 格式強制要求區碼後帶分隔符號，並依賴「市話／分機」上下文拉高分數 |
| `EMAIL` | `+0.15` | 要求具合法 `@` 與兩碼以上頂級域，避免誤抓一般 `@username` 標記 |
| `PRIVATE_KEY` | `+0.05` | 標頭本身極具唯一性，命中即達滿分 `1.00` |
| `CONNECTION_STRING` | `+0.30` | 要求明確 JDBC 協定或含帳密 `@主機` 結構，排除一般無帳密網址 |

---

## 4. 對應程式碼實作

### 4.1 原始碼位置對照

| 職責 | 原始碼檔案 | 行號範圍 |
| :--- | :--- | :---: |
| 資訊熵門檻常數（API Key `3.2` / JWT `3.5`） | [Re2jPatternDetectionEngine.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/Re2jPatternDetectionEngine.java) | `L47-L52` |
| 第二段「一票否決」校驗呼叫點 | [Re2jPatternDetectionEngine.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/Re2jPatternDetectionEngine.java) | `L107-L114` |
| 縣市對照表、身分證／居留證檢核 | [PatternChecksumValidators.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/validator/support/PatternChecksumValidators.java) | `L19-L85`, `L240-L276` |
| 台灣 2023 新制公司統一編號檢核 | [PatternChecksumValidators.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/validator/support/PatternChecksumValidators.java) | `L96-L124` |
| 信用卡 Luhn 演算法檢核 | [PatternChecksumValidators.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/validator/support/PatternChecksumValidators.java) | `L132-L165` |
| 內部私有 IPv4（RFC 1918 + 127/8）驗證 | [PatternChecksumValidators.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/validator/support/PatternChecksumValidators.java) | `L173-L204` |
| Shannon Entropy 資訊熵計算 | [PatternChecksumValidators.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/validator/support/PatternChecksumValidators.java) | `L215-L230` |

### 4.2 偵測引擎「一票否決」呼叫點與門檻常數（`Re2jPatternDetectionEngine.java`）

```java
// 資訊熵門檻常數（L47-L52）
private static final double MIN_API_KEY_ENTROPY = 3.2;
private static final double MIN_JWT_ENTROPY = 3.5;

// 第二段（確定性演算法校驗）：檢核碼／Luhn／私有網段／資訊熵不通過者直接淘汰，防止假陽性誤報（L107-L114）
boolean validationPassed = true;
if (spec.validator() != null) {
    validationPassed = spec.validator().test(matchedText);
    if (!validationPassed) {
        continue;
    }
}
```

### 4.3 台灣身分證與新／舊式居留證檢核（`PatternChecksumValidators.java`）

```java
private static final Map<Character, Integer> TW_AREA_CODES = createTaiwanAreaCodes();
private static final int[] TW_ID_WEIGHTS = {1, 9, 8, 7, 6, 5, 4, 3, 2, 1, 1};

public static boolean isValidTaiwanNationalId(String raw) {
    if (raw == null || raw.length() != 10) {
        return false;
    }
    String upper = raw.toUpperCase(Locale.ROOT);
    Integer areaCode = TW_AREA_CODES.get(upper.charAt(0));
    char gender = upper.charAt(1);
    if (areaCode == null || (gender != '1' && gender != '2')) {
        return false;
    }
    return verifyTaiwanTenCharChecksum(areaCode, gender - '0', upper);
}

public static boolean isValidTaiwanResidentCertificate(String raw) {
    if (raw == null || raw.length() != 10) {
        return false;
    }
    String upper = raw.toUpperCase(Locale.ROOT);
    Integer areaCode = TW_AREA_CODES.get(upper.charAt(0));
    if (areaCode == null) {
        return false;
    }
    char second = upper.charAt(1);
    int secondDigit;
    if (second == '8' || second == '9') {
        secondDigit = second - '0';
    } else if (second >= 'A' && second <= 'D') {
        Integer secondArea = TW_AREA_CODES.get(second);
        if (secondArea == null) {
            return false;
        }
        secondDigit = secondArea % 10;
    } else {
        return false;
    }
    return verifyTaiwanTenCharChecksum(areaCode, secondDigit, upper);
}

private static boolean verifyTaiwanTenCharChecksum(int areaCode, int secondDigit, String upper) {
    int[] digits = new int[11];
    digits[0] = areaCode / 10;
    digits[1] = areaCode % 10;
    digits[2] = secondDigit;
    for (int i = 2; i < 10; i++) {
        char ch = upper.charAt(i);
        if (ch < '0' || ch > '9') {
            return false;
        }
        digits[i + 1] = ch - '0';
    }
    int sum = 0;
    for (int i = 0; i < 11; i++) {
        sum += digits[i] * TW_ID_WEIGHTS[i];
    }
    return sum % 10 == 0;
}

private static Map<Character, Integer> createTaiwanAreaCodes() {
    Map<Character, Integer> codes = new HashMap<>();
    String letters = "ABCDEFGHJKLMNPQRSTUVXYWZIO";
    int[] values = {
        10, 11, 12, 13, 14, 15, 16, 17, 18, 19,
        20, 21, 22, 23, 24, 25, 26, 27, 28, 29,
        30, 31, 32, 33, 34, 35
    };
    for (int i = 0; i < letters.length(); i++) {
        codes.put(letters.charAt(i), values[i]);
    }
    return Map.copyOf(codes);
}
```

### 4.4 台灣公司統一編號 2023 新制檢核（`PatternChecksumValidators.java:L96-L124`）

```java
private static final int[] TW_UBN_WEIGHTS = {1, 2, 1, 2, 1, 2, 4, 1};

public static boolean isValidTaiwanUnifiedBusinessNo(String raw) {
    if (raw == null || raw.length() != 8) {
        return false;
    }
    int sum = 0;
    boolean allZero = true;
    for (int i = 0; i < 8; i++) {
        char ch = raw.charAt(i);
        if (ch < '0' || ch > '9') {
            return false;
        }
        int digit = ch - '0';
        if (digit != 0) {
            allZero = false;
        }
        int product = digit * TW_UBN_WEIGHTS[i];
        sum += (product / 10) + (product % 10);
    }
    if (allZero) {
        return false;
    }
    if (sum % 5 == 0) {
        return true;
    }
    return raw.charAt(6) == '7' && (sum + 1) % 5 == 0;
}
```

### 4.5 信用卡 Luhn、私有 IPv4 與 Shannon Entropy（`PatternChecksumValidators.java:L132-L230`）

```java
public static boolean isValidCreditCardLuhn(String raw) {
    if (raw == null) {
        return false;
    }
    String digits = raw.replaceAll("[-\\s]", "");
    if (digits.length() < 13 || digits.length() > 19) {
        return false;
    }
    boolean allSame = true;
    char first = digits.charAt(0);
    int sum = 0;
    boolean doubleDigit = false;
    for (int i = digits.length() - 1; i >= 0; i--) {
        char ch = digits.charAt(i);
        if (ch < '0' || ch > '9') {
            return false;
        }
        if (ch != first) {
            allSame = false;
        }
        int d = ch - '0';
        if (doubleDigit) {
            d *= 2;
            if (d > 9) {
                d -= 9;
            }
        }
        sum += d;
        doubleDigit = !doubleDigit;
    }
    return !allSame && sum % 10 == 0;
}

public static boolean isValidPrivateIpv4(String raw) {
    if (raw == null) {
        return false;
    }
    String[] parts = raw.split("\\.");
    if (parts.length != 4) {
        return false;
    }
    int[] octets = new int[4];
    for (int i = 0; i < 4; i++) {
        if (parts[i].isEmpty() || parts[i].length() > 3) {
            return false;
        }
        int val;
        try {
            val = Integer.parseInt(parts[i]);
        } catch (NumberFormatException ex) {
            return false;
        }
        if (val < 0 || val > 255) {
            return false;
        }
        octets[i] = val;
    }
    int first = octets[0];
    int second = octets[1];
    return first == 10
        || (first == 172 && second >= 16 && second <= 31)
        || (first == 192 && second == 168)
        || first == 127;
}

public static double shannonEntropy(String value) {
    if (value == null || value.isEmpty()) {
        return 0.0;
    }
    Map<Character, Integer> frequencies = new HashMap<>();
    for (int i = 0; i < value.length(); i++) {
        frequencies.merge(value.charAt(i), 1, Integer::sum);
    }
    double entropy = 0.0;
    double length = value.length();
    for (int count : frequencies.values()) {
        double probability = count / length;
        entropy -= probability * (Math.log(probability) / Math.log(2.0));
    }
    return entropy;
}
```

---

## 5. 本階段維護檢核清單

- [ ] **法規異動追蹤**：若台灣政府日後調整身分證、居留證或統一編號檢核公式，須同步更新本文件與對應演算法。
- [ ] **熵值門檻調校**：若導入新的固定長度短金鑰（例如 16 字元以內），因短字串理論最大資訊熵較低，調整門檻前須以真實金鑰與假範例樣本實測分佈。
- [ ] **公網 IP 或專屬內網段擴充**：目前預設僅攔截 RFC 1918 與 `127/8`；若需保護企業專屬 CGNAT／VPC 或公開網段，可直接透過 API 新增規則並選用參數化驗證器 `CIDR_MATCH`（`validatorConfig.cidrs`）。
- [ ] **跨國檢核碼與外掛擴充（Function Configurable）**：本階段已升級為開放式 `PatternValidatorStrategy` 註冊表（`GET /api/v1/dlp/pattern-rules/validators`），支援透過 JSON `validatorConfig` 免寫碼配置 `WEIGHTED_MODULO`（如日本 My Number）、`MOD97_IBAN`（歐盟 IBAN）、`CIDR_MATCH` 與 `SHANNON_ENTROPY`，詳見 [可自訂正則規則庫設計書](../../02-architecture/custom-pattern-rule-design.md)。
