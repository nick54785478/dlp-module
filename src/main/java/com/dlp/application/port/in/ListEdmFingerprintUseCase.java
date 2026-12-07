package com.dlp.application.port.in;

import com.dlp.application.shared.query.ListEdmFingerprintQuery;
import com.dlp.application.shared.view.EdmFingerprintSearchedView;

/**
 * 多條件分頁檢索 EDM 指紋庫入站埠（Inbound Port / UseCase）。
 */
public interface ListEdmFingerprintUseCase {

    /**
     * 依啟用狀態、資料集分類與關鍵字分頁檢索 EDM 指紋庫。
     *
     * @param query 複合查詢物件
     * @return 分頁檢索投影視圖
     */
    EdmFingerprintSearchedView execute(ListEdmFingerprintQuery query);
}
