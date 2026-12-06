# 計分階段一：格式初篩與基礎分（Format Screening）維護手冊

> **上級文件**：[純文字機敏資料掃描、計分與處置機制說明書](../text-inspection-mechanism-maintenance.md)  
> **階段定位**：三段式防誤報評分的第一道防線，負責在毫秒內從整段待檢文字中圈出所有「外觀符合機敏特徵」的候選區間並賦予基礎分。

---

## 1. 階段目標與運作原則

1. **分類開關前置過濾**：本階段**只針對當前套用策略有啟用的機敏分類**執行掃描；未列入策略啟用清單的分類完全略過，不浪費掃描資源也不會產生命中。
2. **線性掃描防癱瘓原則**：所有格式比對規則均須具備線性時間複雜度，禁止使用易引發指數級回溯（Catastrophic Backtracking）的複雜巢狀量詞，確保即使遇到數十萬字或惡意構造的長字串也不會造成服務停頓。
3. **中英文混排邊界行為**：
   * 規則中的詞邊界（`\b`）將英數字與底線視為詞字元，將**中文字元、全形標點與空白**視為非詞字元。
   * 因此中文字緊鄰英數證號（例如 `身分證A123456789確認`、`統編24536806請核對`）時，詞邊界仍可正確切出 `A123456789` 與 `24536806`，不會因沒有空白隔開而漏抓。
   * 反之，若證號被夾在更長的英數字串中（例如 `ORDERA12345678900`），則不會被誤切出來。
4. **候選區間記錄**：每一筆初篩命中皆以半開區間 `[startIndex, endIndex)` 標記起訖字元位置（含起點、不含終點），交由第二階段演算法校驗。

---

## 2. 基礎分設計準則

基礎分反映「**光看文字外觀，這段字串真的是機敏資料的先驗機率**」：

| 外觀辨識度層級 | 建議基礎分區間 | 代表類型 | 設計思維 |
| :--- | :---: | :--- | :--- |
| **極高（專屬標頭）** | `0.90` ～ `0.95` | PEM 私鑰標頭 | 自然文本中幾乎不可能巧合出現，單看外觀即可高度確信 |
| **高（專屬前綴／結構）** | `0.50` ～ `0.60` | API Key、JWT、連線字串、Email、台灣手機 | 具有鮮明前綴或固定符號結構，誤報機率較低 |
| **中（固定長度＋檢核碼）** | `0.40` | 台灣身分證、居留證、信用卡號、台灣市話 | 需搭配第二段檢核碼與第三段上下文進一步拉高信心值 |
| **低（純數字易撞號）** | `0.30` ～ `0.35` | 8 碼統一編號、內部 IPv4 | 容易與日期（如 `20261203`）、訂單號、版本號撞號，刻意壓低基礎分 |

---

## 3. 12 類結構化格式規則完整維護表

| 分類代碼 | 基礎分 | 格式比對規則（語意與正規表示） | 允許變體 / 正例 | 不會命中 / 反例 |
| :--- | :---: | :--- | :--- | :--- |
| `TW_NATIONAL_ID` | `0.40` | 不分大小寫：1 碼英文字母 + `1` 或 `2` + 8 碼數字<br>`(?i)\b[A-Z][12]\d{8}\b` | `A123456789`、`a223456789`、`身分證A123456789號` | `A312345678`（第二碼非 1/2）、`AB123456789`（超過 10 碼） |
| `TW_RESIDENT_CERTIFICATE` | `0.40` | 不分大小寫：1 碼英文字母 + (`8`/`9` 或 `A`–`D`) + 8 碼數字<br>`(?i)\b[A-Z](?:[89]|[A-D])\d{8}\b` | `A800000014`（新制）、`AC01234567`（舊制） | `A512345678`（第二碼非法）、`AE12345678`（第二碼超出 A–D） |
| `TW_UNIFIED_BUSINESS_NO` | `0.30` | 連續 8 碼數字<br>`\b\d{8}\b` | `24536806`、`10458574`、`統編24536806` | `2453-6806`（含分隔符不視為統編）、`123456789`（9 碼） |
| `TW_MOBILE_PHONE` | `0.50` | `+886`/`886` 開頭接 `9xx-xxx-xxx`，或 `09xx-xxx-xxx`（容許 `-` 或空白分隔）<br>`(?:\+?886[- ]?9\d{2}[- ]?\d{3}[- ]?\d{3}\|\b09\d{2}[- ]?\d{3}[- ]?\d{3}\b)` | `0912345678`、`0912-345-678`、`+886-912-345-678`、`0912 345 678` | `0812345678`（非 09 開頭）、`091234567`（少 1 碼） |
| `TW_LANDLINE_PHONE` | `0.40` | 區碼 `02`–`08` + 分隔符號（`-`/空白/`)`）+ 3～4 碼 + 選用分隔符 + 4 碼<br>`\b0[2-8][- )]\d{3,4}[- ]?\d{4}\b` | `02-2345-6789`、`04 22345678`、`03-512-3456` | `0223456789`（無分隔符避免與一般 10 碼數字混淆） |
| `CREDIT_CARD` | `0.40` | 4-4-4-4（16 碼）、4-6-5（Amex 15 碼）或連續 13–16 碼數字（容許 `-`/空白）<br>`\b(?:\d{4}[- ]?\d{4}[- ]?\d{4}[- ]?\d{4}\|\d{4}[- ]?\d{6}[- ]?\d{5}\|\d{13,16})\b` | `4532-0151-1283-0366`、`4532 0151 1283 0366`、`4532015112830366` | `123456789012`（僅 12 碼）、`1234-5678-9012`（少一組） |
| `EMAIL` | `0.55` | 標準電子郵件格式（本機名 `@` 網域 `.` 至少 2 碼頂級域）<br>`\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b` | `alice.chen@example.com`、`ops+alert@corp.tw` | `user@localhost`（無頂級網域）、`@example.com`（缺帳號） |
| `INTERNAL_IP` | `0.35` | 四段 1～3 碼數字以 `.` 分隔<br>`\b(?:\d{1,3}\.){3}\d{1,3}\b` | `10.20.30.40`、`192.168.1.100`、`172.16.0.5` | `10.20.30`（僅 3 段）、`v1.2.3.4`（緊鄰英文字母 `v`） |
| `API_KEY` | `0.50` | 常見雲端與 AI 服務固定前綴：AWS (`AKIA`+16)、Google (`AIza`+35)、GitHub (`ghp_`+36)、OpenAI 類 (`sk-`+20+)<br>`(?:AKIA[0-9A-Z]{16}\|AIza[0-9A-Za-z_-]{35}\|ghp_[0-9A-Za-z]{36}\|sk-[A-Za-z0-9_-]{20,})` | `AKIAIOSFODNN7EXAMPLE`、`sk-proj9X4kL2mN8pQ1rS7tV3wZ6yB0cD5fG` | `sk-short123`（長度不足 20 碼） |
| `JWT_TOKEN` | `0.55` | 三段以 `.` 分隔之 Base64URL 字串，前兩段須以 `eyJ`（`{"` 編碼）開頭<br>`\beyJ[A-Za-z0-9_-]{10,}\.eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\b` | 標準三段式 JWT 權杖 | 僅兩段或非 JSON Header 之 Base64 字串 |
| `PRIVATE_KEY` | `0.95` | PEM 私鑰標準起始標頭（含 RSA / EC / DSA / OPENSSH / ENCRYPTED 變體）<br>`-----BEGIN (?:RSA \|EC \|DSA \|OPENSSH \|ENCRYPTED )?PRIVATE KEY-----` | `-----BEGIN RSA PRIVATE KEY-----`、`-----BEGIN PRIVATE KEY-----` | `-----BEGIN PUBLIC KEY-----`（公鑰非機密，不誤報） |
| `CONNECTION_STRING` | `0.55` | 常見 JDBC 連線字串，或含 `帳號:密碼@主機` 之資料庫／佇列 URI<br>`(?i)(?:jdbc:(?:postgresql\|mysql\|mariadb\|oracle\|sqlserver\|h2):[^\s"']+\|(?:mongodb(?:\+srv)?\|postgres(?:ql)?\|mysql\|redis\|amqp)://[^\s"':]+:[^\s"'@]+@[^\s"']+)` | `jdbc:postgresql://10.0.0.5:5432/prod`、`redis://:secret@10.0.0.9:6379` | `https://example.com`、`mongodb://localhost:27017`（未帶帳密） |

---

## 4. 對應程式碼實作

### 4.1 原始碼位置對照

| 職責 | 原始碼檔案 | 行號範圍 |
| :--- | :--- | :---: |
| 單條規則與三段分數規格定義 | [PatternRuleSpec.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/model/PatternRuleSpec.java) | `L23-L32` |
| 依 `enabledTypes` 查表與 RE2/J 線性初篩迴圈 | [Re2jPatternDetectionEngine.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/Re2jPatternDetectionEngine.java) | `L84-L106` |
| 12 類內建格式規則預編譯註冊表 | [Re2jPatternDetectionEngine.java](../../../src/main/java/com/dlp/infrastructure/engine/detection/pattern/Re2jPatternDetectionEngine.java) | `L200-L336` |

### 4.2 規則規格定義（`PatternRuleSpec.java`）

```java
public record PatternRuleSpec(
        SensitivityType sensitivityType,
        Pattern compiledPattern,
        Predicate<String> validator,
        double baseScore,
        double validationBoostScore,
        double contextBoostScore,
        List<String> contextKeywords
) {
}
```

### 4.3 分類開關過濾與 RE2/J 格式初篩（`Re2jPatternDetectionEngine.java:L84-L106`）

```java
public List<DetectionFindingGottenResult> scan(String content, Set<SensitivityType> enabledTypes) {
    if (content == null || content.isEmpty() || enabledTypes == null || enabledTypes.isEmpty()) {
        return List.of();
    }
    // 預先轉小寫一份，供所有規則的上下文視窗比對重複使用，避免迴圈內反覆配置字串
    String lowerContent = content.toLowerCase(Locale.ROOT);
    List<DetectionFindingGottenResult> findings = new ArrayList<>();

    // 依策略勾選的分類逐一查表執行對應偵測規則
    for (SensitivityType type : enabledTypes) {
        PatternRuleSpec spec = ruleRegistry.get(type);
        if (spec == null) {
            // 非結構化規則類型（如 CUSTOM_KEYWORD、PERSON_NAME）交由其他偵測引擎處理，此處略過
            continue;
        }

        // 第一段（格式初篩）：以預編譯 RE2/J 線性正則找出所有候選區間 [start, end)
        Matcher matcher = spec.compiledPattern().matcher(content);
        while (matcher.find()) {
            int start = matcher.start();
            int end = matcher.end();
            String matchedText = content.substring(start, end);
            // ... 交由第二段演算法校驗與第三段上下文加權
        }
    }
    return findings;
}
```

### 4.4 12 類結構化規則預編譯表（`Re2jPatternDetectionEngine.java:L200-L336`）

```java
private static Map<SensitivityType, PatternRuleSpec> buildDefaultRules() {
    Map<SensitivityType, PatternRuleSpec> rules = new EnumMap<>(SensitivityType.class);

    // 1. 台灣國民身分證字號：基礎 0.40 + 校驗 0.40 + 上下文 0.20
    rules.put(SensitivityType.TW_NATIONAL_ID, new PatternRuleSpec(
        SensitivityType.TW_NATIONAL_ID,
        Pattern.compile("(?i)\\b[A-Z][12]\\d{8}\\b"),
        PatternChecksumValidators::isValidTaiwanNationalId,
        0.40, 0.40, 0.20,
        List.of("身分證", "身分證字號", "身份證", "國民身分證", "id", "national id", "roc id")
    ));

    // 2. 台灣新舊式居留證：基礎 0.40 + 校驗 0.40 + 上下文 0.20
    rules.put(SensitivityType.TW_RESIDENT_CERTIFICATE, new PatternRuleSpec(
        SensitivityType.TW_RESIDENT_CERTIFICATE,
        Pattern.compile("(?i)\\b[A-Z](?:[89]|[A-D])\\d{8}\\b"),
        PatternChecksumValidators::isValidTaiwanResidentCertificate,
        0.40, 0.40, 0.20,
        List.of("居留證", "統一證號", "外僑", "arc", "resident")
    ));

    // 3. 台灣公司統一編號（8碼）：基礎 0.30 + 校驗 0.30 + 上下文 0.35
    rules.put(SensitivityType.TW_UNIFIED_BUSINESS_NO, new PatternRuleSpec(
        SensitivityType.TW_UNIFIED_BUSINESS_NO,
        Pattern.compile("\\b\\d{8}\\b"),
        PatternChecksumValidators::isValidTaiwanUnifiedBusinessNo,
        0.30, 0.30, 0.35,
        List.of("統編", "統一編號", "營利事業", "發票", "tax id", "ubn", "gui")
    ));

    // 4. 台灣手機號碼：基礎 0.50 + 校驗 0.20 + 上下文 0.25
    rules.put(SensitivityType.TW_MOBILE_PHONE, new PatternRuleSpec(
        SensitivityType.TW_MOBILE_PHONE,
        Pattern.compile("(?:\\+?886[- ]?9\\d{2}[- ]?\\d{3}[- ]?\\d{3}|\\b09\\d{2}[- ]?\\d{3}[- ]?\\d{3}\\b)"),
        value -> true,
        0.50, 0.20, 0.25,
        List.of("手機", "行動電話", "電話", "聯絡", "mobile", "phone", "tel")
    ));

    // 5. 台灣市話號碼：基礎 0.40 + 校驗 0.15 + 上下文 0.30
    rules.put(SensitivityType.TW_LANDLINE_PHONE, new PatternRuleSpec(
        SensitivityType.TW_LANDLINE_PHONE,
        Pattern.compile("\\b0[2-8][- )]\\d{3,4}[- ]?\\d{4}\\b"),
        value -> true,
        0.40, 0.15, 0.30,
        List.of("市話", "電話", "分機", "公司電話", "tel", "phone")
    ));

    // 6. 信用卡號：基礎 0.40 + 校驗 0.40 + 上下文 0.20
    rules.put(SensitivityType.CREDIT_CARD, new PatternRuleSpec(
        SensitivityType.CREDIT_CARD,
        Pattern.compile("\\b(?:\\d{4}[- ]?\\d{4}[- ]?\\d{4}[- ]?\\d{4}|\\d{4}[- ]?\\d{6}[- ]?\\d{5}|\\d{13,16})\\b"),
        PatternChecksumValidators::isValidCreditCardLuhn,
        0.40, 0.40, 0.20,
        List.of("信用卡", "卡號", "刷卡", "visa", "mastercard", "jcb", "credit card", "card")
    ));

    // 7. 電子郵件地址：基礎 0.55 + 校驗 0.15 + 上下文 0.20
    rules.put(SensitivityType.EMAIL, new PatternRuleSpec(
        SensitivityType.EMAIL,
        Pattern.compile("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b"),
        value -> true,
        0.55, 0.15, 0.20,
        List.of("信箱", "電郵", "電子郵件", "email", "e-mail", "mail")
    ));

    // 8. 內部私有 IPv4：基礎 0.35 + 校驗 0.25 + 上下文 0.25
    rules.put(SensitivityType.INTERNAL_IP, new PatternRuleSpec(
        SensitivityType.INTERNAL_IP,
        Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b"),
        PatternChecksumValidators::isValidPrivateIpv4,
        0.35, 0.25, 0.25,
        List.of("內網", "伺服器", "主機", "位址", "ip", "host", "server", "internal")
    ));

    // 9. 雲端／AI 服務 API Key：基礎 0.50 + 熵校驗 0.40 + 上下文 0.10
    rules.put(SensitivityType.API_KEY, new PatternRuleSpec(
        SensitivityType.API_KEY,
        Pattern.compile("(?:AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{35}|ghp_[0-9A-Za-z]{36}|sk-[A-Za-z0-9_-]{20,})"),
        value -> PatternChecksumValidators.shannonEntropy(value) >= MIN_API_KEY_ENTROPY,
        0.50, 0.40, 0.10,
        List.of("api", "key", "token", "secret", "金鑰", "密鑰", "憑證")
    ));

    // 10. JWT 權杖：基礎 0.55 + 熵校驗 0.35 + 上下文 0.10
    rules.put(SensitivityType.JWT_TOKEN, new PatternRuleSpec(
        SensitivityType.JWT_TOKEN,
        Pattern.compile("\\beyJ[A-Za-z0-9_-]{10,}\\.eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\b"),
        value -> PatternChecksumValidators.shannonEntropy(value) >= MIN_JWT_ENTROPY,
        0.55, 0.35, 0.10,
        List.of("jwt", "bearer", "authorization", "token", "權杖")
    ));

    // 11. PEM 格式私鑰標頭：基礎 0.95 + 校驗 0.05 + 上下文 0.00
    rules.put(SensitivityType.PRIVATE_KEY, new PatternRuleSpec(
        SensitivityType.PRIVATE_KEY,
        Pattern.compile("-----BEGIN (?:RSA |EC |DSA |OPENSSH |ENCRYPTED )?PRIVATE KEY-----"),
        value -> true,
        0.95, 0.05, 0.0,
        List.of("private key", "私鑰", "pem")
    ));

    // 12. 資料庫或服務連線字串：基礎 0.55 + 校驗 0.30 + 上下文 0.15
    rules.put(SensitivityType.CONNECTION_STRING, new PatternRuleSpec(
        SensitivityType.CONNECTION_STRING,
        Pattern.compile("(?i)(?:jdbc:(?:postgresql|mysql|mariadb|oracle|sqlserver|h2):[^\\s\"']+|(?:mongodb(?:\\+srv)?|postgres(?:ql)?|mysql|redis|amqp)://[^\\s\"':]+:[^\\s\"'@]+@[^\\s\"']+)"),
        value -> true,
        0.55, 0.30, 0.15,
        List.of("datasource", "jdbc", "connection", "連線字串", "資料庫", "password")
    ));

    return Map.copyOf(rules);
}
```

---

## 5. 本階段維護檢核清單

新增或修改格式規則時，維護人員須逐項確認：

- [ ] **中英文相鄰測試**：確認規則在「中文＋機敏值＋中文」（無空白分隔）情境下可正確切出起訖索引。
- [ ] **回溯風險檢查**：規則內不可出現 `(a+)+`、`(a|aa)+` 等嵌套重複量詞，且避免使用反向引用（Backreference）與複雜 Lookahead/Lookbehind。
- [ ] **跨規則重疊評估**：例如 16 碼信用卡號同時會包含 8 碼子字串，但因 `\b` 詞邊界保護不會誤觸 `TW_UNIFIED_BUSINESS_NO`；新增純數字規則時須特別測試是否與既有的統編、卡號、電話互相干擾。
- [ ] **基礎分校準**：確認 `基礎分 + 第二段校驗加分`（無上下文分數）在預設策略（`0.4 / 0.7 / 0.9`）下的處置落點符合業務預期，再決定是否調高或調低基礎分。
