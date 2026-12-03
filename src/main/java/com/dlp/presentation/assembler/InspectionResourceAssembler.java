package com.dlp.presentation.assembler;

import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.dto.InspectionGottenResult;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.presentation.resource.in.InspectTextResource;
import com.dlp.presentation.resource.out.FindingDetectedResource;
import com.dlp.presentation.resource.out.TextInspectedResource;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 掃描表現層防腐組裝器（Anti-Corruption Layer Assembler）。
 * <p>
 * 負責將外部請求載體 {@link InspectTextResource} 轉為應用層命令 {@link InspectTextCommand}，
 * 並將掃描結果 DTO {@link InspectionGottenResult} 組裝為回應載體 {@link TextInspectedResource}。
 */
@Component
public class InspectionResourceAssembler {

    /**
     * 將純文字掃描請求載體轉換為應用層掃描命令。
     *
     * @param resource 純文字掃描請求載體
     * @return 純文字掃描命令物件
     */
    public InspectTextCommand toCommand(InspectTextResource resource) {
        Objects.requireNonNull(resource, "resource must not be null");
        PolicyId policyId = (resource.policyId() == null || resource.policyId().isBlank())
                ? null
                : new PolicyId(resource.policyId().trim());
        return new InspectTextCommand(
                policyId,
                resource.channel(),
                resource.content(),
                Boolean.TRUE.equals(resource.enableL2AiCheck()),
                resource.traceId()
        );
    }

    /**
     * 將掃描執行結果 DTO 轉換為對外回應載體。
     *
     * @param result 掃描執行結果 DTO
     * @return 純文字掃描回應載體
     */
    public TextInspectedResource toInspectedResource(InspectionGottenResult result) {
        Objects.requireNonNull(result, "result must not be null");
        List<FindingDetectedResource> findingResources = result.findings().stream()
                .map(this::toFindingResource)
                .toList();
        return new TextInspectedResource(
                result.inspectionId().value(),
                result.action(),
                result.highestScore(),
                findingResources,
                result.processedContent(),
                result.detectedMimeType(),
                result.inspectedAt()
        );
    }

    private FindingDetectedResource toFindingResource(DetectionFindingGottenResult finding) {
        return new FindingDetectedResource(
                finding.sensitivityType(),
                finding.span().startIndex(),
                finding.span().endIndex(),
                finding.score().value(),
                finding.detectorName(),
                finding.maskedSnippet()
        );
    }
}
