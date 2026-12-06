package com.dlp.application.assembler;

import com.dlp.application.shared.dto.AuditFindingGottenResult;
import com.dlp.application.shared.dto.AuditGottenResult;
import com.dlp.application.shared.dto.AuditSearchedResult;
import com.dlp.application.shared.dto.AuditStatisticsGottenResult;
import com.dlp.application.shared.view.AuditFindingGottenView;
import com.dlp.application.shared.view.AuditGottenView;
import com.dlp.application.shared.view.AuditSearchedView;
import com.dlp.application.shared.view.AuditStatisticsGottenView;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 去敏稽核查詢資料組裝器（Application Layer Assembler）。
 * <p>
 * 嚴守 DTO／View 純資料載體規範，集中執行稽核 DTO 與唯讀投影視圖之間的轉換。
 */
@Component
public class AuditDtoAssembler {

    /**
     * 將單筆去敏命中明細 DTO 轉換為唯讀投影視圖。
     *
     * @param finding 去敏命中明細 DTO
     * @return 單筆去敏命中明細投影視圖
     */
    public AuditFindingGottenView toFindingView(AuditFindingGottenResult finding) {
        Objects.requireNonNull(finding, "finding must not be null");
        return new AuditFindingGottenView(
                finding.findingId(),
                finding.sensitivityType(),
                finding.startIndex(),
                finding.endIndex(),
                finding.confidenceScore(),
                finding.detectorName(),
                finding.maskedSnippet(),
                finding.createdAt()
        );
    }

    /**
     * 將單筆去敏稽核紀錄 DTO 轉換為唯讀投影視圖。
     *
     * @param result 去敏稽核紀錄 DTO
     * @return 單筆去敏稽核投影視圖
     */
    public AuditGottenView toView(AuditGottenResult result) {
        Objects.requireNonNull(result, "result must not be null");
        List<AuditFindingGottenView> findingViews = result.findings() == null
                ? List.of()
                : result.findings().stream().map(this::toFindingView).toList();
        return new AuditGottenView(
                result.inspectionId().value(),
                result.traceId(),
                result.policyId().value(),
                result.channel(),
                result.detectedMimeType(),
                result.action(),
                result.highestScore(),
                result.findingCount(),
                result.detectedTypes() == null ? List.of() : List.copyOf(result.detectedTypes()),
                result.inspectedAt(),
                findingViews
        );
    }

    /**
     * 將分頁去敏稽核檢索結果 DTO 轉換為分頁唯讀投影視圖。
     *
     * @param searched 分頁檢索結果 DTO
     * @return 分頁去敏稽核投影視圖
     */
    public AuditSearchedView toSearchedView(AuditSearchedResult searched) {
        Objects.requireNonNull(searched, "searched must not be null");
        List<AuditGottenView> items = searched.items() == null
                ? List.of()
                : searched.items().stream().map(this::toView).toList();
        return new AuditSearchedView(
                items,
                searched.totalCount(),
                searched.page(),
                searched.size(),
                searched.totalPages()
        );
    }

    /**
     * 將去敏稽核統計摘要 DTO 轉換為統計唯讀投影視圖。
     *
     * @param statistics 稽核統計摘要 DTO
     * @return 稽核統計摘要投影視圖
     */
    public AuditStatisticsGottenView toStatisticsView(AuditStatisticsGottenResult statistics) {
        Objects.requireNonNull(statistics, "statistics must not be null");
        return new AuditStatisticsGottenView(
                statistics.totalAuditCount(),
                statistics.totalFindingCount(),
                statistics.blockedCount(),
                statistics.maskedCount(),
                statistics.auditedCount(),
                statistics.delegatedEncryptCount(),
                statistics.countByAction() == null ? Map.of() : Map.copyOf(statistics.countByAction()),
                statistics.countByChannel() == null ? Map.of() : Map.copyOf(statistics.countByChannel()),
                statistics.countBySensitivityType() == null ? Map.of() : Map.copyOf(statistics.countBySensitivityType()),
                statistics.countByDetector() == null ? Map.of() : Map.copyOf(statistics.countByDetector())
        );
    }
}
