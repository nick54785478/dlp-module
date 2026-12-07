package com.dlp.presentation.assembler;

import com.dlp.application.shared.command.CreateEdmFingerprintCommand;
import com.dlp.application.shared.command.ImportEdmFingerprintCommand;
import com.dlp.application.shared.command.ImportEdmFingerprintCommand.ImportEdmFingerprintItem;
import com.dlp.application.shared.command.UpdateEdmFingerprintCommand;
import com.dlp.application.shared.dto.EdmFingerprintCreatedResult;
import com.dlp.application.shared.dto.EdmFingerprintImportedResult;
import com.dlp.application.shared.dto.EdmFingerprintUpdatedResult;
import com.dlp.application.shared.view.EdmFingerprintGottenView;
import com.dlp.application.shared.view.EdmFingerprintSearchedView;
import com.dlp.application.shared.vo.EdmFingerprintId;
import com.dlp.presentation.resource.in.CreateEdmFingerprintResource;
import com.dlp.presentation.resource.in.ImportEdmFingerprintResource;
import com.dlp.presentation.resource.in.UpdateEdmFingerprintResource;
import com.dlp.presentation.resource.out.EdmFingerprintCreatedResource;
import com.dlp.presentation.resource.out.EdmFingerprintImportedResource;
import com.dlp.presentation.resource.out.EdmFingerprintListedResource;
import com.dlp.presentation.resource.out.EdmFingerprintRetrievedResource;
import com.dlp.presentation.resource.out.EdmFingerprintUpdatedResource;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * EDM 指紋庫表現層資源防腐組裝器（Presentation Assembler）。
 * <p>
 * 嚴守純資料載體規範，集中負責 Request Resource → Application Command 與
 * Application DTO／View → Response Resource 的雙向轉換。
 */
@Component
public class EdmFingerprintResourceAssembler {

    /**
     * 將單筆新增請求載體轉換為應用層新增命令。
     *
     * @param body 新增請求載體
     * @return 新增 EDM 指紋命令
     */
    public CreateEdmFingerprintCommand toCreateCommand(CreateEdmFingerprintResource body) {
        return new CreateEdmFingerprintCommand(
                body.fingerprintHash(),
                body.rawValue(),
                body.datasetName(),
                body.externalRefId(),
                body.maskedHint(),
                body.description(),
                body.enabled() == null || body.enabled()
        );
    }

    /**
     * 將批次匯入請求載體轉換為應用層批次匯入命令。
     *
     * @param body 批次匯入請求載體
     * @return 批次匯入 EDM 指紋命令
     */
    public ImportEdmFingerprintCommand toImportCommand(ImportEdmFingerprintResource body) {
        List<ImportEdmFingerprintItem> items = body.items() == null
                ? List.of()
                : body.items().stream()
                        .map(item -> new ImportEdmFingerprintItem(
                                item.fingerprintHash(),
                                item.rawValue(),
                                item.externalRefId(),
                                item.maskedHint(),
                                item.description()
                        ))
                        .toList();
        return new ImportEdmFingerprintCommand(
                body.datasetName(),
                items,
                body.skipDuplicates() == null || body.skipDuplicates(),
                body.enabled() == null || body.enabled()
        );
    }

    /**
     * 將更新請求載體與路徑識別碼轉換為應用層更新命令。
     *
     * @param fingerprintId 指紋識別碼路徑參數
     * @param body          更新請求載體
     * @return 更新 EDM 指紋命令
     */
    public UpdateEdmFingerprintCommand toUpdateCommand(String fingerprintId, UpdateEdmFingerprintResource body) {
        return new UpdateEdmFingerprintCommand(
                new EdmFingerprintId(fingerprintId),
                body.datasetName(),
                body.externalRefId(),
                body.maskedHint(),
                body.description(),
                Boolean.TRUE.equals(body.enabled())
        );
    }

    /**
     * 將新增結果 DTO 轉換為建立回應載體。
     *
     * @param result 新增完成 DTO
     * @return 建立回應載體
     */
    public EdmFingerprintCreatedResource toCreatedResource(EdmFingerprintCreatedResult result) {
        return new EdmFingerprintCreatedResource(
                result.fingerprintId().value(),
                result.fingerprintHash(),
                result.datasetName(),
                result.externalRefId(),
                result.maskedHint(),
                result.description(),
                result.builtIn(),
                result.enabled(),
                result.updatedAt()
        );
    }

    /**
     * 將批次匯入結果 DTO 轉換為匯入統計回應載體。
     *
     * @param result 批次匯入統計 DTO
     * @return 批次匯入統計回應載體
     */
    public EdmFingerprintImportedResource toImportedResource(EdmFingerprintImportedResult result) {
        return new EdmFingerprintImportedResource(
                result.datasetName(),
                result.importedCount(),
                result.skippedDuplicateCount(),
                result.totalActiveFingerprints()
        );
    }

    /**
     * 將更新結果 DTO 轉換為更新回應載體。
     *
     * @param result 更新完成 DTO
     * @return 更新回應載體
     */
    public EdmFingerprintUpdatedResource toUpdatedResource(EdmFingerprintUpdatedResult result) {
        return new EdmFingerprintUpdatedResource(
                result.fingerprintId().value(),
                result.fingerprintHash(),
                result.datasetName(),
                result.externalRefId(),
                result.maskedHint(),
                result.description(),
                result.builtIn(),
                result.enabled(),
                result.updatedAt()
        );
    }

    /**
     * 將單筆查詢視圖轉換為明細回應載體。
     *
     * @param view 單筆查詢視圖
     * @return 單筆明細回應載體
     */
    public EdmFingerprintRetrievedResource toRetrievedResource(EdmFingerprintGottenView view) {
        return new EdmFingerprintRetrievedResource(
                view.fingerprintId(),
                view.fingerprintHash(),
                view.datasetName(),
                view.externalRefId(),
                view.maskedHint(),
                view.description(),
                view.builtIn(),
                view.enabled(),
                view.updatedAt()
        );
    }

    /**
     * 將分頁清單視圖轉換為列表回應載體。
     *
     * @param searched 分頁清單視圖
     * @return 列表回應載體
     */
    public EdmFingerprintListedResource toListedResource(EdmFingerprintSearchedView searched) {
        List<EdmFingerprintRetrievedResource> items = searched.items() == null
                ? List.of()
                : searched.items().stream().map(this::toRetrievedResource).toList();
        return new EdmFingerprintListedResource(
                items,
                searched.totalCount(),
                searched.page(),
                searched.size(),
                searched.totalPages()
        );
    }
}
