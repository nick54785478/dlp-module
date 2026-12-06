package com.dlp.application.port.in;

import com.dlp.application.shared.command.DeleteDictionaryKeywordCommand;
import com.dlp.application.shared.exception.DictionaryKeywordNotFoundException;

/**
 * 刪除自訂敏感詞彙並立即熱重載線上詞典之入站埠（Inbound Port / UseCase）。
 */
public interface DeleteDictionaryKeywordUseCase {

    /**
     * 刪除自訂敏感詞彙並觸發詞典熱重載；系統預載之內建詞彙（{@code builtIn = true}）禁止硬刪除。
     *
     * @param command 刪除敏感詞彙命令物件
     * @throws DictionaryKeywordNotFoundException 當查無指定詞彙識別碼時拋出
     * @throws IllegalArgumentException           當嘗試刪除系統內建詞彙時拋出
     */
    void execute(DeleteDictionaryKeywordCommand command);
}
