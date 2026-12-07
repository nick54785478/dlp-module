package com.dlp.application.assembler;

import com.dlp.application.shared.command.SaveEdmFingerprintCommand;
import com.dlp.application.shared.dto.EdmFingerprintCreatedResult;
import com.dlp.application.shared.dto.EdmFingerprintGottenResult;
import com.dlp.application.shared.dto.EdmFingerprintImportedResult;
import com.dlp.application.shared.dto.EdmFingerprintSearchedResult;
import com.dlp.application.shared.dto.EdmFingerprintUpdatedResult;
import com.dlp.application.shared.view.EdmFingerprintGottenView;
import com.dlp.application.shared.view.EdmFingerprintSearchedView;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * EDM 指紋庫應用層 DTO 與 View Projection 資料組裝器（Application Assembler）。
 * <p>
 * 嚴守純資料載體單一職責原則，集中負責將 {@link EdmFingerprintGottenResult} 與
 * {@link EdmFingerprintSearchedResult} 轉換為查詢端視圖物件。
 */
@Component
public class EdmFingerprintDtoAssembler {

    /**
     * 將新建持久化命令組裝為 EDM 指紋建立完成結果 DTO（不含明文）。
     *
     * @param command 已完成持久化之指紋寫入命令
     * @return 指紋建立完成結果 DTO
     */
    public EdmFingerprintCreatedResult toCreatedResult(SaveEdmFingerprintCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return new EdmFingerprintCreatedResult(
                command.fingerprintId(),
                command.fingerprintHash(),
                command.datasetName(),
                command.externalRefId(),
                command.maskedHint(),
                command.description(),
                command.builtIn(),
                command.enabled(),
                command.updatedAt()
        );
    }

    /**
     * 將更新持久化命令組裝為 EDM 指紋更新完成結果 DTO（不含明文）。
     *
     * @param command 已完成持久化之指紋寫入命令
     * @return 指紋更新完成結果 DTO
     */
    public EdmFingerprintUpdatedResult toUpdatedResult(SaveEdmFingerprintCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return new EdmFingerprintUpdatedResult(
                command.fingerprintId(),
                command.fingerprintHash(),
                command.datasetName(),
                command.externalRefId(),
                command.maskedHint(),
                command.description(),
                command.builtIn(),
                command.enabled(),
                command.updatedAt()
        );
    }

    /**
     * 組裝批次匯入完成統計結果 DTO。
     *
     * @param datasetName             本次匯入歸屬之資料集分類
     * @param importedCount           成功新增入庫筆數
     * @param skippedDuplicateCount   略過重複筆數
     * @param totalActiveFingerprints 目前線上啟用中之指紋總筆數
     * @return 批次匯入完成結果 DTO
     */
    public EdmFingerprintImportedResult toImportedResult(
            String datasetName,
            int importedCount,
            int skippedDuplicateCount,
            int totalActiveFingerprints
    ) {
        return new EdmFingerprintImportedResult(
                datasetName,
                importedCount,
                skippedDuplicateCount,
                totalActiveFingerprints
        );
    }

    /**
     * 將單筆 EDM 指紋 DTO 轉換為查詢視圖。
     *
     * @param result 單筆指紋 DTO
     * @return 單筆指紋投影視圖
     */
    public EdmFingerprintGottenView toView(EdmFingerprintGottenResult result) {
        return new EdmFingerprintGottenView(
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
     * 將分頁檢索結果 DTO 轉換為列表投影視圖。
     *
     * @param searched 分頁檢索結果 DTO
     * @return 清單投影視圖
     */
    public EdmFingerprintSearchedView toSearchedView(EdmFingerprintSearchedResult searched) {
        List<EdmFingerprintGottenView> views = searched.items() == null
                ? List.of()
                : searched.items().stream().map(this::toView).toList();
        return new EdmFingerprintSearchedView(
                views,
                searched.totalCount(),
                searched.page(),
                searched.size(),
                searched.totalPages()
        );
    }
}
