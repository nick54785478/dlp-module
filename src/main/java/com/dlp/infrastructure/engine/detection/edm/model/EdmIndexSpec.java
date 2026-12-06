package com.dlp.infrastructure.engine.detection.edm.model;

/**
 * L1 企業精準名單比對（EDM）引擎不可變索引規格（Pure Data Carrier）。
 * <p>
 * 封裝 Guava {@code BloomFilter} 容量、目標誤判率、加鹽雜湊金鹽、二次精準確認開關、
 * 分詞正規化參數與命中信心分數，由 {@code config} 層組裝注入至 {@code BloomFilterEdmEngine}，
 * 保持引擎層不直接耦合 Spring 配置註解。
 *
 * @param enabled                  是否啟用 EDM 偵測引擎
 * @param salt                     Salted SHA-256 企業專屬鹽值（啟用時不可空白，用於防範彩虹表反推）
 * @param expectedInsertions       預估載入名單筆數（供 BloomFilter 計算最佳位元陣列大小）
 * @param fpp                      BloomFilter 目標假陽性率（介於 0.0 與 1.0 之間，例如 0.001）
 * @param exactConfirmationEnabled 是否啟用第二道精準雜湊集合確認（預設 true，可達成 0% 假陽性）
 * @param matchScore               命中精準名單時賦予之信心分數（0.0 ~ 1.0，預設 0.95）
 * @param minTokenLength           候選 Token 正規化後之最小字元長度（過濾高頻無意義短詞）
 * @param stripSeparators          正規化時是否移除連字號與空白（使不同格式之卡號／手機號對齊同一指紋）
 * @param enableCjkNgram           是否啟用中文連續字元滑動視窗分詞（供純中文 VIP 姓名比對用）
 * @param cjkMinLen                中文滑動視窗最小字數（至少為 2）
 * @param cjkMaxLen                中文滑動視窗最大字數（須大於或等於 {@code cjkMinLen}）
 */
public record EdmIndexSpec(
        boolean enabled,
        String salt,
        long expectedInsertions,
        double fpp,
        boolean exactConfirmationEnabled,
        double matchScore,
        int minTokenLength,
        boolean stripSeparators,
        boolean enableCjkNgram,
        int cjkMinLen,
        int cjkMaxLen
) {

    /**
     * 建立 EDM 索引規格並驗證所有參數合法性。
     *
     * @throws IllegalArgumentException 當啟用狀態下鹽值空白或任一數值超出有效範圍時拋出
     */
    public EdmIndexSpec {
        // 檢核 1：EDM 啟用時強制要求非空白鹽值，防範未加鹽裸雜湊遭彩虹表反推
        if (enabled && (salt == null || salt.isBlank())) {
            throw new IllegalArgumentException("EDM salt must not be blank when EDM is enabled");
        }
        // 檢核 2：預估筆數須為正數，供 Guava BloomFilter 計算位元陣列最佳容量
        if (expectedInsertions <= 0) {
            throw new IllegalArgumentException("expectedInsertions must be positive");
        }
        // 檢核 3：目標假陽性率須嚴格落於 (0, 1) 開區間，避免 Guava 建構失敗或失去過濾意義
        if (Double.isNaN(fpp) || fpp <= 0.0 || fpp >= 1.0) {
            throw new IllegalArgumentException("fpp must be strictly between 0.0 and 1.0");
        }
        // 檢核 4：命中分數須落於系統統一信心分數範圍 [0.0, 1.0]
        if (Double.isNaN(matchScore) || matchScore < 0.0 || matchScore > 1.0) {
            throw new IllegalArgumentException("matchScore must be between 0.0 and 1.0");
        }
        // 檢核 5：最小分詞長度至少為 1，建議維持 >= 6 以過濾高頻無意義短碼
        if (minTokenLength < 1) {
            throw new IllegalArgumentException("minTokenLength must be at least 1");
        }
        // 檢核 6：中文滑動視窗最小字數至少為 2（避免單漢字暴增雜訊）且上限不可小於下限
        if (cjkMinLen < 2 || cjkMaxLen < cjkMinLen) {
            throw new IllegalArgumentException("cjkMinLen must be >= 2 and cjkMaxLen >= cjkMinLen");
        }
        salt = salt == null ? "" : salt;
    }
}
