package com.dlp.application.port.in;

import com.dlp.application.shared.query.GetEdmFingerprintQuery;
import com.dlp.application.shared.view.EdmFingerprintGottenView;

/**
 * 查詢單筆 EDM 指紋明細入站埠（Inbound Port / UseCase）。
 */
public interface GetEdmFingerprintUseCase {

    /**
     * 依指紋識別碼查詢單筆 EDM 指紋明細視圖。
     *
     * @param query 單筆指紋查詢物件
     * @return 單筆指紋投影視圖
     */
    EdmFingerprintGottenView execute(GetEdmFingerprintQuery query);
}
