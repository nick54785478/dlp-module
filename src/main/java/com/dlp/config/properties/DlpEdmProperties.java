package com.dlp.config.properties;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * L1 企業精準名單比對（EDM）外部化屬性配置（Configuration Layer）。
 * <p>
 * 綁定 {@code dlp.edm.*} 設定，所有環境相關預設值與環境變數（{@code DLP_EDM_*}）皆統一集中於
 * {@code application.yml} 管理，本類別不硬編碼敏感鹽值或環境參數；正式環境應透過環境變數注入
 * {@code DLP_EDM_SALT} 並優先使用來源端預先雜湊完成的 {@code prehashedFingerprints}。
 */
@ConfigurationProperties(prefix = "dlp.edm")
public class DlpEdmProperties {

    /**
     * 是否啟用 EDM 精準名單偵測引擎（對應環境變數：{@code DLP_EDM_ENABLED}）
     */
    private boolean enabled;

    /**
     * Salted SHA-256 企業專屬鹽值（對應環境變數：{@code DLP_EDM_SALT}；啟用時不可為空）
     */
    private String salt;

    /**
     * 預估載入之精準名單筆數（對應環境變數：{@code DLP_EDM_EXPECTED_INSERTIONS}）
     */
    private long expectedInsertions;

    /**
     * Guava BloomFilter 目標假陽性率（對應環境變數：{@code DLP_EDM_FPP}）
     */
    private double fpp;

    /**
     * 是否啟用第二道精準雜湊集合確認（對應環境變數：{@code DLP_EDM_EXACT_CONFIRMATION_ENABLED}）
     */
    private boolean exactConfirmationEnabled;

    /**
     * 命中精準名單時賦予之信心分數（對應環境變數：{@code DLP_EDM_MATCH_SCORE}）
     */
    private double matchScore;

    /**
     * 候選 Token 正規化後之最小字元長度（對應環境變數：{@code DLP_EDM_MIN_TOKEN_LENGTH}）
     */
    private int minTokenLength;

    /**
     * 正規化時是否移除連字號與空白分隔符（對應環境變數：{@code DLP_EDM_STRIP_SEPARATORS}）
     */
    private boolean stripSeparators;

    /**
     * 是否啟用中文連續字元滑動視窗分詞（對應環境變數：{@code DLP_EDM_ENABLE_CJK_NGRAM}）
     */
    private boolean enableCjkNgram;

    /**
     * 中文滑動視窗最小字數（對應環境變數：{@code DLP_EDM_CJK_MIN_LEN}）
     */
    private int cjkMinLen;

    /**
     * 中文滑動視窗最大字數（對應環境變數：{@code DLP_EDM_CJK_MAX_LEN}）
     */
    private int cjkMaxLen;

    /**
     * 是否允許透過管理 API 傳入原始值進行即時雜湊匯入（正式環境預設 false，強制僅收 64 碼預先雜湊指紋；
     * 對應環境變數：{@code DLP_EDM_ALLOW_RAW_IMPORT}）
     */
    private boolean allowRawImport = false;

    /**
     * 來源端預先加鹽計算完成之 64 碼小寫 SHA-256 指紋清單（選配啟動預載，可由 {@code DLP_EDM_PREHASHED_FINGERPRINTS} 注入；
     * 正式營運動態名單統一透過 {@code /api/v1/dlp/edm-fingerprints} 資料庫維護）
     */
    private List<String> prehashedFingerprints = new ArrayList<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getSalt() {
        return salt;
    }

    public void setSalt(String salt) {
        this.salt = salt;
    }

    public long getExpectedInsertions() {
        return expectedInsertions;
    }

    public void setExpectedInsertions(long expectedInsertions) {
        this.expectedInsertions = expectedInsertions;
    }

    public double getFpp() {
        return fpp;
    }

    public void setFpp(double fpp) {
        this.fpp = fpp;
    }

    public boolean isExactConfirmationEnabled() {
        return exactConfirmationEnabled;
    }

    public void setExactConfirmationEnabled(boolean exactConfirmationEnabled) {
        this.exactConfirmationEnabled = exactConfirmationEnabled;
    }

    public double getMatchScore() {
        return matchScore;
    }

    public void setMatchScore(double matchScore) {
        this.matchScore = matchScore;
    }

    public int getMinTokenLength() {
        return minTokenLength;
    }

    public void setMinTokenLength(int minTokenLength) {
        this.minTokenLength = minTokenLength;
    }

    public boolean isStripSeparators() {
        return stripSeparators;
    }

    public void setStripSeparators(boolean stripSeparators) {
        this.stripSeparators = stripSeparators;
    }

    public boolean isEnableCjkNgram() {
        return enableCjkNgram;
    }

    public void setEnableCjkNgram(boolean enableCjkNgram) {
        this.enableCjkNgram = enableCjkNgram;
    }

    public int getCjkMinLen() {
        return cjkMinLen;
    }

    public void setCjkMinLen(int cjkMinLen) {
        this.cjkMinLen = cjkMinLen;
    }

    public int getCjkMaxLen() {
        return cjkMaxLen;
    }

    public void setCjkMaxLen(int cjkMaxLen) {
        this.cjkMaxLen = cjkMaxLen;
    }

    public boolean isAllowRawImport() {
        return allowRawImport;
    }

    public void setAllowRawImport(boolean allowRawImport) {
        this.allowRawImport = allowRawImport;
    }

    public List<String> getPrehashedFingerprints() {
        return prehashedFingerprints;
    }

    public void setPrehashedFingerprints(List<String> prehashedFingerprints) {
        this.prehashedFingerprints = prehashedFingerprints == null
                ? new ArrayList<>()
                : new ArrayList<>(prehashedFingerprints);
    }
}
