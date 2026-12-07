package com.dlp.application.assembler;

import com.dlp.application.shared.command.RecordAuditCommand;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.dto.DocumentInspectedResult;
import com.dlp.application.shared.dto.TextInspectedResult;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.InspectionId;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 掃描檢查應用層資料組裝器（Assembler）。
 * <p>
 * 專責組裝純文字掃描完成結果 DTO（{@link TextInspectedResult}）、文件檔案掃描完成結果 DTO
 * （{@link DocumentInspectedResult}）與去敏稽核命令（{@link RecordAuditCommand}），
 * 確保 DTO 維持純資料載體職責。
 */
@Component
public class InspectionDtoAssembler {

    /**
     * 組裝純文字掃描完成結果 DTO。
     *
     * @param inspectionId     檢查唯一識別碼
     * @param action           最終處置動作
     * @param highestScore     最高偵測信心分數
     * @param findings         達標之命中結果清單
     * @param processedContent 處置後文字內容（阻斷時為 null）
     * @param detectedMimeType 固定為 {@code text/plain}
     * @param inspectedAt      掃描完成時間
     * @return 純文字掃描完成結果 DTO
     */
    public TextInspectedResult toTextInspectedResult(
            InspectionId inspectionId,
            DispositionAction action,
            double highestScore,
            List<DetectionFindingGottenResult> findings,
            String processedContent,
            String detectedMimeType,
            Instant inspectedAt
    ) {
        return new TextInspectedResult(
                inspectionId,
                action,
                highestScore,
                findings == null ? List.of() : List.copyOf(findings),
                processedContent,
                detectedMimeType,
                inspectedAt
        );
    }

    /**
     * 組裝文件檔案掃描完成結果 DTO。
     *
     * @param inspectionId     檢查唯一識別碼
     * @param fileName         上傳之原始檔案名稱
     * @param detectedMimeType 依 Magic Bytes 辨識之真實檔案 MIME 類型
     * @param action           最終處置動作
     * @param highestScore     最高偵測信心分數
     * @param findings         達標之命中結果清單
     * @param processedContent 處置後抽取文字內容（阻斷時為 null）
     * @param inspectedAt      掃描完成時間
     * @return 文件檔案掃描完成結果 DTO
     */
    public DocumentInspectedResult toDocumentInspectedResult(
            InspectionId inspectionId,
            String fileName,
            String detectedMimeType,
            DispositionAction action,
            double highestScore,
            List<DetectionFindingGottenResult> findings,
            String processedContent,
            Instant inspectedAt
    ) {
        return new DocumentInspectedResult(
                inspectionId,
                fileName,
                detectedMimeType,
                action,
                highestScore,
                findings == null ? List.of() : List.copyOf(findings),
                processedContent,
                inspectedAt
        );
    }

    /**
     * 將掃描檢查結果組裝為去敏稽核落盤命令物件。
     *
     * @param inspectionId     檢查唯一識別碼
     * @param traceId          外部追蹤識別碼
     * @param policyId         套用之防護策略識別碼
     * @param channel          資料輸入管道
     * @param detectedMimeType 真實 MIME 類型
     * @param action           最終處置動作
     * @param highestScore     最高偵測信心分數
     * @param findings         已含去敏遮罩片段之命中清單
     * @param occurredAt       事件發生時間
     * @return 去敏稽核紀錄命令物件
     */
    public RecordAuditCommand toAuditCommand(
            InspectionId inspectionId,
            String traceId,
            PolicyId policyId,
            ContentChannel channel,
            String detectedMimeType,
            DispositionAction action,
            double highestScore,
            List<DetectionFindingGottenResult> findings,
            Instant occurredAt
    ) {
        List<DetectionFindingGottenResult> safeFindings = findings == null ? List.of() : List.copyOf(findings);
        Set<SensitivityType> detectedTypes = extractDetectedTypes(safeFindings);
        return new RecordAuditCommand(
                inspectionId,
                traceId,
                policyId,
                channel,
                detectedMimeType,
                action,
                highestScore,
                detectedTypes,
                safeFindings,
                occurredAt
        );
    }

    private static Set<SensitivityType> extractDetectedTypes(List<DetectionFindingGottenResult> findings) {
        if (findings == null || findings.isEmpty()) {
            return Set.of();
        }
        Set<SensitivityType> types = new LinkedHashSet<>();
        for (DetectionFindingGottenResult finding : findings) {
            if (finding != null && finding.sensitivityType() != null) {
                types.add(finding.sensitivityType());
            }
        }
        return Set.copyOf(types);
    }
}
