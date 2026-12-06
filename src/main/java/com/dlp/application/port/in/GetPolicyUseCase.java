package com.dlp.application.port.in;

import com.dlp.application.shared.query.GetPolicyQuery;
import com.dlp.application.shared.view.PolicyGottenView;

/**
 * 查詢單一 DLP 防護策略入站埠（Inbound Port / Use Case）。
 * <p>
 * 對應 CQRS 讀取端合約，依指定策略識別碼回傳唯讀投影視圖。
 */
public interface GetPolicyUseCase {

    /**
     * 依策略識別碼查詢單一防護策略。
     *
     * @param query 查詢單一策略之 Query 物件
     * @return 防護策略讀取投影視圖
     */
    PolicyGottenView execute(GetPolicyQuery query);
}
