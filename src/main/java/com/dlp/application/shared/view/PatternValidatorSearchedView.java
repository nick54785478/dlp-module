package com.dlp.application.shared.view;

import java.util.List;

/**
 * 可用 L1 驗證器清單唯讀投影視圖（CQRS Read Projection / Pure Data Carrier）。
 *
 * @param items      所有已註冊之驗證器清單
 * @param totalCount 總筆數
 */
public record PatternValidatorSearchedView(
        List<PatternValidatorGottenView> items,
        int totalCount
) {
}
