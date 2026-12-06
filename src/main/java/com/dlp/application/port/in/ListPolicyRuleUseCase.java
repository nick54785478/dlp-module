package com.dlp.application.port.in;

import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.query.ListPolicyRuleQuery;
import com.dlp.application.shared.view.PolicyRuleOverrideSearchedView;

/**
 * 查詢指定防護策略下所有規則覆寫設定入站埠（Inbound Port / UseCase）。
 */
public interface ListPolicyRuleUseCase {

    /**
     * 查詢目標防護策略目前設定之所有規則覆寫明細。
     *
     * @param query 查詢條件物件（包含目標策略識別碼）
     * @return 該策略之規則覆寫清單投影視圖
     * @throws PolicyNotFoundException 當目標防護策略不存在時拋出
     */
    PolicyRuleOverrideSearchedView execute(ListPolicyRuleQuery query);
}
