package com.dlp.application.shared.query;

/**
 * 查詢 DLP 防護策略清單查詢物件（Query）。
 * <p>
 * 傳遞至 {@code ListPolicyUseCase} 依條件檢索防護策略列表。
 *
 * @param enabledOnly 是否僅查詢目前啟用中的策略
 * @param keyword     名稱或說明關鍵字過濾條件（可為 null）
 */
public record ListPolicyQuery(
        boolean enabledOnly,
        String keyword
) {
}
