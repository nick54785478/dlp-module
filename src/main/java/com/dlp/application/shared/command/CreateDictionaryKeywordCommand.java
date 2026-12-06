package com.dlp.application.shared.command;

/**
 * 新增敏感詞彙命令物件（CQRS Command - Pure Data Carrier）。
 *
 * @param keyword         敏感關鍵字原文（不可空白，具不分大小寫唯一性）
 * @param category        詞彙業務分類（如 {@code CLASSIFICATION}、{@code PROJECT_CODE}、{@code BLACKLIST}）
 * @param confidenceScore 命中信心分數（0.0 ~ 1.0）
 * @param description     詞彙說明（選填）
 * @param enabled         建立後是否立即啟用並載入線上自動機
 */
public record CreateDictionaryKeywordCommand(
        String keyword,
        String category,
        double confidenceScore,
        String description,
        boolean enabled
) {
}
