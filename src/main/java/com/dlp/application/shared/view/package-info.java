/**
 * 應用層：CQRS 查詢投影視圖物件（View Projections，Pure Data Carriers）。
 * <p>
 * 遵循 {@code N + Gotten/Searched + View} 命名規範，作為純資料載體供 Query UseCase 回傳予表現層，
 * 不含任何領域模型轉換邏輯（統一由 {@code application/assembler} 負責轉換）。
 */
package com.dlp.application.shared.view;
