package com.dlp.application.shared.query;

import com.dlp.application.shared.vo.EdmFingerprintId;

/**
 * 查詢單筆 EDM 指紋明細之查詢物件（CQRS Query，Pure Data Carrier）。
 *
 * @param fingerprintId 目標指紋條目識別碼
 */
public record GetEdmFingerprintQuery(EdmFingerprintId fingerprintId) {
}
