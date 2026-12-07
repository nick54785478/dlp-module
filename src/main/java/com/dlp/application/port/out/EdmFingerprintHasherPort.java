package com.dlp.application.port.out;

/**
 * EDM 指紋正規化與加鹽單向雜湊轉換出站埠（Outbound Port）。
 * <p>
 * 隔離底層雜湊演算法、鹽值設定與遮罩引擎細節，供應用層在寫入資料庫前驗證預先雜湊指紋格式，
 * 或於系統開啟 {@code allow-raw-import} 時即時將輸入原值轉為不可逆 64 碼 Salted SHA-256 指紋
 * 與去敏顯示提示（絕不落盤明文）。
 */
public interface EdmFingerprintHasherPort {

    /**
     * 查詢系統是否允許透過管理 API 傳入原始值進行即時雜湊匯入（正式環境預設為 {@code false}）。
     *
     * @return {@code true} 表示允許接收 {@code rawValue} 並於落盤前即時雜湊
     */
    boolean isRawImportAllowed();

    /**
     * 驗證並正規化來源端預先計算之 64 碼十六進位 SHA-256 指紋。
     *
     * @param prehashedFingerprint 外部提供之 64 碼指紋字串
     * @return 轉小寫並通過檢核之 64 碼合法指紋
     * @throws IllegalArgumentException 當格式非 64 碼十六進位字串時拋出
     */
    String normalizePrehashed(String prehashedFingerprint);

    /**
     * 依據系統統一正規化規則與企業鹽值將原始值轉為不可逆 64 碼小寫 Salted SHA-256 指紋。
     *
     * @param rawValue 原始輸入值（僅於記憶體中即時計算，絕不留存或記錄）
     * @return 64 碼小寫 Salted SHA-256 指紋
     * @throws IllegalArgumentException 當原值正規化後為空或系統不允許原始值匯入時拋出
     */
    String hashRawValue(String rawValue);

    /**
     * 為即時雜湊匯入的原始值產出不可逆去敏顯示提示（如 {@code A12****789}），供管理後台辨識。
     *
     * @param rawValue 原始輸入值
     * @return 不可逆部分遮罩提示字串
     */
    String generateMaskedHint(String rawValue);
}
