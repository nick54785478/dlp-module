package com.dlp.presentation.assembler;

import com.dlp.application.shared.view.AuditFindingGottenView;
import com.dlp.application.shared.view.AuditGottenView;
import com.dlp.application.shared.view.AuditSearchedView;
import com.dlp.application.shared.view.AuditStatisticsGottenView;
import com.dlp.presentation.resource.out.AuditFindingRetrievedResource;
import com.dlp.presentation.resource.out.AuditListedResource;
import com.dlp.presentation.resource.out.AuditRetrievedResource;
import com.dlp.presentation.resource.out.AuditStatisticsRetrievedResource;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 去敏稽核表現層防腐組裝器（Anti-Corruption Layer Assembler）。
 * <p>
 * 嚴格隔離應用層唯讀投影視圖（View）與表現層純資料回應載體（Resource），
 * 確保所有 Resource 類別維持純資料載體職責。
 */
@Component
public class AuditResourceAssembler {

    /**
     * 將單筆去敏命中明細視圖轉換為回應載體。
     *
     * @param view 去敏命中明細視圖
     * @return 去敏命中明細回應載體
     */
    public AuditFindingRetrievedResource toFindingResource(AuditFindingGottenView view) {
        Objects.requireNonNull(view, "view must not be null");
        return new AuditFindingRetrievedResource(
                view.findingId(),
                view.sensitivityType(),
                view.startIndex(),
                view.endIndex(),
                view.confidenceScore(),
                view.detectorName(),
                view.maskedSnippet(),
                view.createdAt()
        );
    }

    /**
     * 將單筆去敏稽核視圖轉換為回應載體。
     *
     * @param view 單筆去敏稽核視圖
     * @return 單筆去敏稽核回應載體
     */
    public AuditRetrievedResource toRetrievedResource(AuditGottenView view) {
        Objects.requireNonNull(view, "view must not be null");
        List<AuditFindingRetrievedResource> findingResources = view.findings() == null
                ? List.of()
                : view.findings().stream().map(this::toFindingResource).toList();
        return new AuditRetrievedResource(
                view.inspectionId(),
                view.traceId(),
                view.policyId(),
                view.channel(),
                view.detectedMimeType(),
                view.action(),
                view.highestScore(),
                view.findingCount(),
                view.detectedTypes(),
                view.inspectedAt(),
                findingResources
        );
    }

    /**
     * 將分頁去敏稽核視圖轉換為分頁清單回應載體。
     *
     * @param searchedView 分頁去敏稽核投影視圖
     * @return 分頁去敏稽核清單回應載體
     */
    public AuditListedResource toListedResource(AuditSearchedView searchedView) {
        Objects.requireNonNull(searchedView, "searchedView must not be null");
        List<AuditRetrievedResource> items = searchedView.items().stream()
                .map(this::toRetrievedResource)
                .toList();
        return new AuditListedResource(
                items,
                searchedView.totalCount(),
                searchedView.page(),
                searchedView.size(),
                searchedView.totalPages()
        );
    }

    /**
     * 將去敏稽核統計摘要視圖轉換為統計回應載體。
     *
     * @param view 統計摘要視圖
     * @return 統計摘要回應載體
     */
    public AuditStatisticsRetrievedResource toStatisticsResource(AuditStatisticsGottenView view) {
        Objects.requireNonNull(view, "view must not be null");
        return new AuditStatisticsRetrievedResource(
                view.totalAuditCount(),
                view.totalFindingCount(),
                view.blockedCount(),
                view.maskedCount(),
                view.auditedCount(),
                view.delegatedEncryptCount(),
                view.countByAction(),
                view.countByChannel(),
                view.countBySensitivityType(),
                view.countByDetector()
        );
    }
}
