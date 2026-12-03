/**
 * 基礎設施層：去敏稽核紀錄輸出模組（Audit）。
 * <p>
 * 負責將不含明文的稽核事件輸出至結構化日誌、資料庫或外部 SIEM，
 * 由 {@code adapter} 適配至 {@code AuditRecorderPort}。
 */
package com.dlp.infrastructure.audit;
