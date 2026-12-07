/**
 * 基礎設施層：L1 企業精準名單（EDM）指紋庫持久化套件（對應資料表：{@code dlp_edm_fingerprint}）。
 * <p>
 * 嚴守零明文紅線：僅儲存 64 碼小寫 Salted SHA-256 指紋與非敏感管理中繼資料，
 * 絕不落盤任何客戶或員工明文個資，亦不儲存雜湊鹽值。
 */
package com.dlp.infrastructure.persistence.edm;
