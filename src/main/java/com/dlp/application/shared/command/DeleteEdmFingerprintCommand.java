package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.EdmFingerprintId;

/**
 * 刪除自訂 EDM 指紋條目命令物件（CQRS Command，Pure Data Carrier）。
 *
 * @param fingerprintId 欲刪除之自訂指紋條目識別碼（啟動預載種子條目禁止硬刪除）
 */
public record DeleteEdmFingerprintCommand(EdmFingerprintId fingerprintId) {
}
