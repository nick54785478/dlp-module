package com.dlp.application.assembler;

import com.dlp.application.shared.dto.EdmFingerprintGottenResult;
import com.dlp.application.shared.dto.EdmFingerprintSearchedResult;
import com.dlp.application.shared.view.EdmFingerprintGottenView;
import com.dlp.application.shared.view.EdmFingerprintSearchedView;
import java.util.List;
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
