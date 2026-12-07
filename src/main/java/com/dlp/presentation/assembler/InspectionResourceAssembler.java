package com.dlp.presentation.assembler;

import com.dlp.application.shared.command.InspectDocumentCommand;
import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.dto.DocumentInspectedResult;
import com.dlp.application.shared.dto.TextInspectedResult;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.presentation.resource.in.InspectTextResource;
import com.dlp.presentation.resource.out.DocumentInspectedResource;
import com.dlp.presentation.resource.out.FindingDetectedResource;
import com.dlp.presentation.resource.out.TextInspectedResource;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 掃描表現層防腐組裝器（Anti-Corruption Layer Assembler）。
 * <p>
 * 負責將外部請求載體 {@link InspectTextResource} 轉為應用層命令 {@link InspectTextCommand}，
 * 並將掃描結果 DTO（{@link TextInspectedResult}、{@link DocumentInspectedResult}）組裝為對外回應載體。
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
     * 將檔案上傳掃描參數組裝為應用層文件掃描命令（完全隔離 Multipart 技術物件）。
     *
     * @param fileName        原始檔案名稱
     * @param rawContent      檔案原始位元組內容
     * @param policyId        指定套用之防護策略識別碼（可為 null 或空白）
     * @param channel         資料輸入管道（可為 null，預設 DOCUMENT）
     * @param enableL2AiCheck 是否啟用 L2 本地 AI 進階辨識
     * @param traceId         外部請求追蹤識別碼
     * @return 文件掃描命令物件
     */
    public InspectDocumentCommand toDocumentCommand(
            String fileName,
            byte[] rawContent,
            String policyId,
            ContentChannel channel,
            Boolean enableL2AiCheck,
            String traceId
    ) {
        PolicyId resolvedPolicyId = (policyId == null || policyId.isBlank())
                ? null
                : new PolicyId(policyId.trim());
        ContentChannel resolvedChannel = channel == null ? ContentChannel.DOCUMENT : channel;
        return new InspectDocumentCommand(
                resolvedPolicyId,
                resolvedChannel,
                fileName,
                rawContent,
                Boolean.TRUE.equals(enableL2AiCheck),
                traceId
        );
    }

    /**
     * 將純文字掃描完成結果 DTO 轉換為對外回應載體。
     *
     * @param result 純文字掃描完成結果 DTO
     * @return 純文字掃描回應載體
     */
    public TextInspectedResource toInspectedResource(TextInspectedResult result) {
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

    /**
     * 將文件檔案掃描完成結果 DTO 轉換為對外回應載體。
     *
     * @param result 文件檔案掃描完成結果 DTO
     * @return 文件檔案掃描回應載體
     */
    public DocumentInspectedResource toDocumentInspectedResource(DocumentInspectedResult result) {
        Objects.requireNonNull(result, "result must not be null");
        List<FindingDetectedResource> findingResources = result.findings().stream()
                .map(this::toFindingResource)
                .toList();
        return new DocumentInspectedResource(
                result.inspectionId().value(),
                result.fileName(),
                result.detectedMimeType(),
                result.action(),
                result.highestScore(),
                findingResources,
                result.processedContent(),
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
