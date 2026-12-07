package com.dlp.application.port.in;

import com.dlp.application.shared.command.UpdateDictionaryKeywordCommand;
import com.dlp.application.shared.dto.DictionaryKeywordUpdatedResult;
import com.dlp.application.shared.exception.DictionaryKeywordNotFoundException;

/**
 * 更新既有敏感詞彙分類、分數、說明或啟停狀態並立即熱重載之入站埠（Inbound Port / UseCase）。
 */
public interface UpdateDictionaryKeywordUseCase {

    /**
     * 更新既有敏感詞彙（含內建詞調分／停用）並立即熱重載線上詞典快照。
     *
     * @param command 更新敏感詞彙命令物件
     * @return 更新完成之敏感詞彙 DTO
     * @throws DictionaryKeywordNotFoundException 當查無指定詞彙識別碼時拋出
     * @throws IllegalArgumentException           當分類空白或信心分數超出 0.0 ~ 1.0 時拋出
     */
    DictionaryKeywordUpdatedResult execute(UpdateDictionaryKeywordCommand command);
}
