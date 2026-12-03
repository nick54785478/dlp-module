package com.dlp.application.shared.command;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.InspectionId;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * 寫入去敏稽核紀錄命令物件（Command）。
 * <p>
 * 傳遞至 {@code AuditRecorderPort} 執行稽核主表與命中明細落盤。
 * 嚴格遵守稽核隱私原則：僅保存風險摘要與已遮罩之命中明細，絕不包含原始機敏明文。
 *
 * @param inspectionId     檢查唯一識別碼
 * @param traceId          外部追蹤識別碼
 * @param policyId         本次套用之防護策略識別碼
 * @param channel          資料輸入管道
 * @param detectedMimeType 實際偵測到的檔案 MIME 類型
 * @param action           最終處置動作
 * @param highestScore     最高偵測信心分數
 * @param detectedTypes    命中之機敏資料分類集合
 * @param findings         已含去敏遮罩證據片段的命中明細清單
 * @param occurredAt       稽核事件發生時間
 */
public record RecordAuditCommand(
        InspectionId inspectionId,
        String traceId,
        PolicyId policyId,
        ContentChannel channel,
        String detectedMimeType,
        DispositionAction action,
        double highestScore,
        Set<SensitivityType> detectedTypes,
        List<DetectionFindingGottenResult> findings,
        Instant occurredAt
) {
}
