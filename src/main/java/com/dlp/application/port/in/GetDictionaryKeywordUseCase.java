package com.dlp.application.port.in;

import com.dlp.application.shared.exception.DictionaryKeywordNotFoundException;
import com.dlp.application.shared.query.GetDictionaryKeywordQuery;
import com.dlp.application.shared.view.DictionaryKeywordGottenView;

/**
 * 查詢單筆敏感詞彙明細之入站埠（Inbound Port / UseCase）。
 */
public interface GetDictionaryKeywordUseCase {

    /**
     * 依識別碼查詢單筆敏感詞彙唯讀投影視圖。
     *
     * @param query 查詢條件物件
     * @return 單筆敏感詞彙唯讀投影視圖
     * @throws DictionaryKeywordNotFoundException 當查無指定詞彙時拋出
     */
    DictionaryKeywordGottenView execute(GetDictionaryKeywordQuery query);
}
