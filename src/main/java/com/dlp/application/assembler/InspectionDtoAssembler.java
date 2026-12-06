package com.dlp.application.assembler;

import com.dlp.application.shared.command.RecordAuditCommand;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.dto.InspectionGottenResult;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.InspectionId;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.view.InspectionGottenView;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 掃描檢查應用層資料組裝器（Assembler）。
 * <p>
 * 專責組裝掃描檢查結果 DTO（{@link InspectionGottenResult}）、去敏稽核命令（{@link RecordAuditCommand}）
 * 與唯讀查詢投影視圖（{@link InspectionGottenView}），確保 DTO 與 View 維持純資料載體職責。
 */
@Component
public class InspectionDtoAssembler {

    /**
     * 組裝單次掃描檢查執行結果 DTO。
     *
     * @param inspectionId     檢查唯一識別碼
     * @param action           最終處置動作
     * @param highestScore     最高偵測信心分數
     * @param findings         達標之命中結果清單
     * @param processedContent 處置後文字內容（阻斷時為 null）
     * @param detectedMimeType 真實檔案 MIME 類型
     * @param inspectedAt      掃描完成時間
     * @return 掃描檢查執行結果 DTO
     */
    public InspectionGottenResult toResult(
            InspectionId inspectionId,
            DispositionAction action,
            double highestScore,
            List<DetectionFindingGottenResult> findings,
            String processedContent,
            String detectedMimeType,
            Instant inspectedAt
    ) {
        return new InspectionGottenResult(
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

    /**
     * 將掃描結果 DTO 轉換為不含明文的唯讀投影視圖。
     *
     * @param result 掃描檢查結果 DTO
     * @return 掃描檢查查詢投影視圖
     */
    public InspectionGottenView toView(InspectionGottenResult result) {
        Objects.requireNonNull(result, "result must not be null");
        Set<SensitivityType> detectedTypes = extractDetectedTypes(result.findings());
        return new InspectionGottenView(
                result.inspectionId().value(),
                result.action(),
                result.highestScore(),
                result.findings().size(),
                detectedTypes,
                result.detectedMimeType(),
                result.inspectedAt()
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
