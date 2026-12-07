package com.dlp.application.shared.query;

/**
 * 多條件分頁檢索 EDM 指紋庫之查詢物件（CQRS Query，Pure Data Carrier）。
 *
 * @param enabledOnly 是否僅查詢啟用中之指紋
 * @param datasetName 名單資料集篩選（選填，不分大小寫精準比對）
 * @param keyword     模糊篩選關鍵字（比對指紋前綴、資料集、外部識別鍵、去敏提示或備註）
 * @param page        分頁頁碼（從 0 開始）
 * @param size        每頁筆數（預設 20，最大 200）
 */
public record ListEdmFingerprintQuery(
        boolean enabledOnly,
        String datasetName,
        String keyword,
        int page,
        int size
) {
}
