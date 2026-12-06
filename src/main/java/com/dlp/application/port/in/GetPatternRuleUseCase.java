package com.dlp.application.port.in;

import com.dlp.application.shared.query.GetPatternRuleQuery;
import com.dlp.application.shared.view.PatternRuleGottenView;

/**
 * 查詢單筆 L1 正則偵測規則入站埠（Inbound Port / UseCase）。
 */
public interface GetPatternRuleUseCase {

    /**
     * 依規則識別碼查詢單筆正則偵測規則唯讀投影視圖。
     *
     * @param query 查詢單筆正則規則 Query 物件
     * @return 正則規則唯讀投影視圖
     */
    PatternRuleGottenView execute(GetPatternRuleQuery query);
}
