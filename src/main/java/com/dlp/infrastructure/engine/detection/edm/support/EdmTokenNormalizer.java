package com.dlp.infrastructure.engine.detection.edm.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;

/**
 * EDM 文字正規化與加鹽單向雜湊指紋產生工具（Stateless Support Utility）。
 * <p>
 * 確保「離線／啟動期建立索引」與「執行期掃描比對」遵循完全一致的正規化規則，
 * 防範攻擊者透過全形英數、大小寫變化或插入連字號／空白繞過精準名單比對；
 * 同時強制採用企業專屬鹽值 {@code SHA-256(salt + ":" + normalized)} 阻絕彩虹表離線反推。
 */
public final class EdmTokenNormalizer {

    private EdmTokenNormalizer() {
    }

    /**
     * 將原始詞彙執行統一正規化：去除前後空白、Unicode NFKC 全形轉半形、小寫化及選配移除分隔符。
     *
     * @param raw             原始待正規化字串
     * @param stripSeparators 是否移除連字號（{@code -}）與空白字元
     * @return 正規化後的標準字串；若輸入為 {@code null} 則回傳空字串
     */
    public static String normalize(String raw, boolean stripSeparators) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        // Unicode NFKC：將全形英數（如 Ａ１２３）統一轉換為半形（A123）
        String nfkc = Normalizer.normalize(raw.trim(), Normalizer.Form.NFKC);
        String lower = nfkc.toLowerCase(Locale.ROOT);
        if (!stripSeparators) {
            return lower;
        }
        StringBuilder cleaned = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char ch = lower.charAt(i);
            if (ch != '-' && !Character.isWhitespace(ch)) {
                cleaned.append(ch);
            }
        }
        return cleaned.toString();
    }

    /**
     * 針對已完成正規化的字串計算 Salted SHA-256 64 碼小寫十六進位雜湊指紋。
     *
     * @param normalizedToken 已正規化的詞彙
     * @param salt            企業專屬鹽值
     * @return 64 碼小寫十六進位 SHA-256 雜湊指紋
     */
    public static String fingerprint(String normalizedToken, String salt) {
        Objects.requireNonNull(normalizedToken, "normalizedToken must not be null");
        Objects.requireNonNull(salt, "salt must not be null");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String saltedInput = salt + ":" + normalizedToken;
            byte[] hashed = digest.digest(saltedInput.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable in JVM", ex);
        }
    }

    /**
     * 一次執行正規化與加鹽 SHA-256 指紋計算（供索引建置、掃描比對與來源端離線前處理共用）。
     *
     * @param raw             原始字串
     * @param salt            企業專屬鹽值
     * @param stripSeparators 是否移除連字號與空白
     * @return 64 碼小寫十六進位指紋；若正規化後為空字串則回傳空字串
     */
    public static String fingerprintRaw(String raw, String salt, boolean stripSeparators) {
        String normalized = normalize(raw, stripSeparators);
        if (normalized.isEmpty()) {
            return "";
        }
        return fingerprint(normalized, salt);
    }

    /**
     * 驗證並正規化外部匯入之預先計算 SHA-256 指紋（須為 64 碼十六進位字元）。
     *
     * @param prehashed 外部提供之預先雜湊指紋字串
     * @return 轉小寫並去空白後之合法指紋
     * @throws IllegalArgumentException 當指紋格式非 64 碼十六進位字串時拋出
     */
    public static String normalizePrehashedFingerprint(String prehashed) {
        // 檢核 1：預先雜湊指紋不可為 null 或全空白（避免無效空白設定混入索引）
        if (prehashed == null || prehashed.isBlank()) {
            throw new IllegalArgumentException("Prehashed fingerprint must not be blank");
        }
        // 統一去首尾空白並轉小寫，確保與 HexFormat.of() 產出之 64 碼小寫十六進位格式完全對齊
        String trimmed = prehashed.trim().toLowerCase(Locale.ROOT);
        // 檢核 2：SHA-256 摘要固定為 256 bits = 64 碼十六進位字元；長度不符即直接 Fail-Fast 攔截錯誤設定
        //         （例如誤將明文值填入 DLP_EDM_PREHASHED_FINGERPRINTS 或誤用 MD5/SHA-1）
        if (trimmed.length() != 64) {
            throw new IllegalArgumentException("Prehashed SHA-256 fingerprint must be 64 hex characters");
        }
        // 檢核 3：逐字元驗證皆為合法十六進位字元 [0-9a-f]，杜絕夾雜空白、前綴 0x 或非法符號
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            boolean isHex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f');
            if (!isHex) {
                throw new IllegalArgumentException("Prehashed SHA-256 fingerprint contains non-hex character");
            }
        }
        return trimmed;
    }
}
