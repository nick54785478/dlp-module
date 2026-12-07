package com.dlp.presentation.assembler;

import com.dlp.application.shared.command.CreateDictionaryKeywordCommand;
import com.dlp.application.shared.command.UpdateDictionaryKeywordCommand;
import com.dlp.application.shared.dto.DictionaryKeywordCreatedResult;
import com.dlp.application.shared.dto.DictionaryKeywordUpdatedResult;
import com.dlp.application.shared.vo.DictionaryKeywordId;
import com.dlp.application.shared.view.DictionaryKeywordGottenView;
import com.dlp.application.shared.view.DictionaryKeywordSearchedView;
import com.dlp.presentation.resource.in.CreateDictionaryKeywordResource;
import com.dlp.presentation.resource.in.UpdateDictionaryKeywordResource;
import com.dlp.presentation.resource.out.DictionaryKeywordCreatedResource;
import com.dlp.presentation.resource.out.DictionaryKeywordListedResource;
import com.dlp.presentation.resource.out.DictionaryKeywordRetrievedResource;
import com.dlp.presentation.resource.out.DictionaryKeywordUpdatedResource;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 敏感詞典表現層防腐組裝器（Anti-Corruption Layer Assembler）。
 * <p>
 * 嚴格隔離表現層純資料載體（Resource）與應用層 Command／DTO／View，
 * 確保所有請求與回應載體內部皆不含任何轉換邏輯。
 */
@Component
public class DictionaryKeywordResourceAssembler {

    /**
     * 將建立敏感詞彙請求載體轉換為應用層命令物件。
     *
     * @param resource 建立請求載體
     * @return 建立敏感詞彙命令物件
     */
    public CreateDictionaryKeywordCommand toCreateCommand(CreateDictionaryKeywordResource resource) {
        Objects.requireNonNull(resource, "resource must not be null");
        return new CreateDictionaryKeywordCommand(
                resource.keyword(),
                resource.category(),
                resource.confidenceScore(),
                resource.description(),
                resource.enabled() == null || resource.enabled()
        );
    }

    /**
     * 將更新敏感詞彙請求載體與路徑識別碼轉換為應用層命令物件。
     *
     * @param keywordId 路徑識別碼
     * @param resource  更新請求載體
     * @return 更新敏感詞彙命令物件
     */
    public UpdateDictionaryKeywordCommand toUpdateCommand(String keywordId, UpdateDictionaryKeywordResource resource) {
        Objects.requireNonNull(resource, "resource must not be null");
        return new UpdateDictionaryKeywordCommand(
                new DictionaryKeywordId(keywordId),
                resource.category(),
                resource.confidenceScore(),
                resource.description(),
                Boolean.TRUE.equals(resource.enabled())
        );
    }

    /**
     * 將建立完成之敏感詞彙 DTO 轉換為回應載體。
     *
     * @param result 敏感詞彙 DTO
     * @return 建立完成回應載體
     */
    public DictionaryKeywordCreatedResource toCreatedResource(DictionaryKeywordCreatedResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new DictionaryKeywordCreatedResource(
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
     * 將更新完成之敏感詞彙 DTO 轉換為回應載體。
     *
     * @param result 敏感詞彙 DTO
     * @return 更新完成回應載體
     */
    public DictionaryKeywordUpdatedResource toUpdatedResource(DictionaryKeywordUpdatedResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new DictionaryKeywordUpdatedResource(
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
     * 將單筆敏感詞彙唯讀視圖轉換為回應載體。
     *
     * @param view 單筆詞彙投影視圖
     * @return 單筆詞彙回應載體
     */
    public DictionaryKeywordRetrievedResource toRetrievedResource(DictionaryKeywordGottenView view) {
        Objects.requireNonNull(view, "view must not be null");
        return new DictionaryKeywordRetrievedResource(
                view.keywordId(),
                view.keyword(),
                view.category(),
                view.confidenceScore(),
                view.description(),
                view.builtIn(),
                view.enabled(),
                view.updatedAt()
        );
    }

    /**
     * 將敏感詞典清單投影視圖轉換為清單回應載體。
     *
     * @param searchedView 清單投影視圖
     * @return 敏感詞典清單回應載體
     */
    public DictionaryKeywordListedResource toListedResource(DictionaryKeywordSearchedView searchedView) {
        Objects.requireNonNull(searchedView, "searchedView must not be null");
        List<DictionaryKeywordRetrievedResource> items = searchedView.items().stream()
                .map(this::toRetrievedResource)
                .toList();
        return new DictionaryKeywordListedResource(items, searchedView.totalCount());
    }
}
