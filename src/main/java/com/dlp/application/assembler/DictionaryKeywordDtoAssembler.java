package com.dlp.application.assembler;

import com.dlp.application.shared.command.SaveDictionaryKeywordCommand;
import com.dlp.application.shared.dto.DictionaryKeywordCreatedResult;
import com.dlp.application.shared.dto.DictionaryKeywordGottenResult;
import com.dlp.application.shared.dto.DictionaryKeywordSearchedResult;
import com.dlp.application.shared.dto.DictionaryKeywordUpdatedResult;
import com.dlp.application.shared.view.DictionaryKeywordGottenView;
import com.dlp.application.shared.view.DictionaryKeywordSearchedView;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 敏感詞典資料組裝器（Application Layer Assembler）。
 * <p>
 * 嚴守 DTO／View 純資料載體原則，集中執行 {@link DictionaryKeywordGottenResult} 與
 * 唯讀投影視圖（{@link DictionaryKeywordGottenView}、{@link DictionaryKeywordSearchedView}）之間的轉換。
 */
@Component
public class DictionaryKeywordDtoAssembler {

    /**
     * 將新建持久化命令組裝為敏感詞彙建立完成結果 DTO。
     *
     * @param command 已完成持久化之敏感詞彙寫入命令
     * @return 敏感詞彙建立完成結果 DTO
     */
    public DictionaryKeywordCreatedResult toCreatedResult(SaveDictionaryKeywordCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return new DictionaryKeywordCreatedResult(
                command.keywordId(),
                command.keyword(),
                command.normalizedKeyword(),
                command.category(),
                command.confidenceScore(),
                command.description(),
                command.builtIn(),
                command.enabled(),
                command.updatedAt()
        );
    }

    /**
     * 將更新持久化命令組裝為敏感詞彙更新完成結果 DTO。
     *
     * @param command 已完成持久化之敏感詞彙寫入命令
     * @return 敏感詞彙更新完成結果 DTO
     */
    public DictionaryKeywordUpdatedResult toUpdatedResult(SaveDictionaryKeywordCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return new DictionaryKeywordUpdatedResult(
                command.keywordId(),
                command.keyword(),
                command.normalizedKeyword(),
                command.category(),
                command.confidenceScore(),
                command.description(),
                command.builtIn(),
                command.enabled(),
                command.updatedAt()
        );
    }

    /**
     * 將單筆敏感詞彙 DTO 轉換為唯讀投影視圖。
     *
     * @param result 敏感詞彙 DTO
     * @return 單筆敏感詞彙投影視圖
     */
    public DictionaryKeywordGottenView toView(DictionaryKeywordGottenResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new DictionaryKeywordGottenView(
                result.keywordId().value(),
                result.keyword(),
                result.category(),
                result.confidenceScore(),
                result.description(),
                result.builtIn(),
                result.enabled(),
                result.updatedAt()
        );
    }

    /**
     * 將敏感詞典檢索結果 DTO 轉換為清單唯讀投影視圖。
     *
     * @param searched 檢索結果 DTO
     * @return 敏感詞典清單投影視圖
     */
    public DictionaryKeywordSearchedView toSearchedView(DictionaryKeywordSearchedResult searched) {
        Objects.requireNonNull(searched, "searched must not be null");
        List<DictionaryKeywordGottenView> views = searched.items().stream()
                .map(this::toView)
                .toList();
        return new DictionaryKeywordSearchedView(views, searched.totalCount());
    }
}
