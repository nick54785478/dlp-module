package com.dlp.application.port.in;

import com.dlp.application.shared.query.ListPolicyQuery;
import com.dlp.application.shared.view.PolicySearchedView;

/**
 * 檢索 DLP 防護策略清單入站埠（Inbound Port / Use Case）。
 * <p>
 * 對應 CQRS 讀取端合約，依啟用狀態或關鍵字條件回傳符合條件之策略投影集合。
 */
public interface ListPolicyUseCase {

    /**
     * 依查詢條件檢索 DLP 防護策略清單。
     *
     * @param query 檢索策略清單之 Query 物件
     * @return 防護策略清單投影視圖
     */
    PolicySearchedView execute(ListPolicyQuery query);
}
