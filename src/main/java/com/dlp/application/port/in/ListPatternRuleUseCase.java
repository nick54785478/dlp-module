package com.dlp.application.port.in;

import com.dlp.application.shared.query.ListPatternRuleQuery;
import com.dlp.application.shared.view.PatternRuleSearchedView;

/**
 * 檢索 L1 正則偵測規則清單入站埠（Inbound Port / UseCase）。
 */
public interface ListPatternRuleUseCase {

    /**
     * 依篩選條件檢索正則偵測規則清單唯讀投影視圖。
     *
     * @param query 檢索條件 Query 物件
     * @return 正則規則清單投影視圖
     */
    PatternRuleSearchedView execute(ListPatternRuleQuery query);
}
