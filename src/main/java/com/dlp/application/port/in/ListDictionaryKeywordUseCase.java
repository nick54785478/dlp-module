package com.dlp.application.port.in;

import com.dlp.application.shared.query.ListDictionaryKeywordQuery;
import com.dlp.application.shared.view.DictionaryKeywordSearchedView;

/**
 * 依複合條件檢索敏感詞典清單之入站埠（Inbound Port / UseCase）。
 */
public interface ListDictionaryKeywordUseCase {

    /**
     * 依啟用狀態、分類與關鍵字檢索敏感詞彙清單。
     *
     * @param query 複合檢索條件物件
     * @return 敏感詞典清單唯讀投影視圖
     */
    DictionaryKeywordSearchedView execute(ListDictionaryKeywordQuery query);
}
