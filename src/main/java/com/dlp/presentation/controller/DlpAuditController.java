package com.dlp.presentation.controller;

import com.dlp.application.port.in.GetAuditStatisticsUseCase;
import com.dlp.application.port.in.GetAuditUseCase;
import com.dlp.application.port.in.ListAuditUseCase;
import com.dlp.application.shared.query.GetAuditQuery;
import com.dlp.application.shared.query.GetAuditStatisticsQuery;
import com.dlp.application.shared.query.ListAuditQuery;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.InspectionId;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.presentation.assembler.AuditResourceAssembler;
import com.dlp.presentation.resource.out.AuditListedResource;
import com.dlp.presentation.resource.out.AuditRetrievedResource;
import com.dlp.presentation.resource.out.AuditStatisticsRetrievedResource;
import com.dlp.presentation.resource.out.ErrorOccurredResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 去敏稽核紀錄檢索與統計 HTTP 入口控制器（Presentation Layer）。
 * <p>
 * 提供唯讀之去敏稽核主檔分頁檢索、單筆事件含命中明細查詢與多維度資安統計摘要 API，
 * 取代人工進資料庫查表；所有回應均嚴守零明文原則，僅回傳去敏摘要與遮罩證據片段。
 */
@Tag(name = "DLP 去敏稽核查詢與統計", description = "唯讀檢索去敏掃描稽核主檔、單筆命中明細與多維度風險統計摘要（零明文保證）")
@RestController
@RequestMapping("/api/v1/dlp/audits")
public class DlpAuditController {

    private final ListAuditUseCase listUseCase;
    private final GetAuditUseCase getUseCase;
    private final GetAuditStatisticsUseCase statisticsUseCase;
    private final AuditResourceAssembler assembler;

    /**
     * 建構去敏稽核查詢與統計控制器。
     *
     * @param listUseCase       分頁檢索稽核紀錄入站埠
     * @param getUseCase        單筆稽核詳情查詢入站埠
     * @param statisticsUseCase 稽核統計摘要查詢入站埠
     * @param assembler         稽核資源防腐組裝器
     */
    public DlpAuditController(
            ListAuditUseCase listUseCase,
            GetAuditUseCase getUseCase,
            GetAuditStatisticsUseCase statisticsUseCase,
            AuditResourceAssembler assembler
    ) {
        this.listUseCase = Objects.requireNonNull(listUseCase, "listUseCase must not be null");
        this.getUseCase = Objects.requireNonNull(getUseCase, "getUseCase must not be null");
        this.statisticsUseCase = Objects.requireNonNull(statisticsUseCase, "statisticsUseCase must not be null");
        this.assembler = Objects.requireNonNull(assembler, "assembler must not be null");
    }

    /**
     * 依多條件分頁檢索去敏稽核主檔紀錄（依掃描時間由新至舊排序）。
     *
     * @param traceId         外部請求追蹤碼（選填）
     * @param policyId        套用策略識別碼（選填）
     * @param channel         資料輸入管道（選填）
     * @param action          最終處置動作（選填）
     * @param sensitivityType 命中機敏分類（選填）
     * @param from            時間起點 UTC ISO-8601（選填）
     * @param to              時間終點 UTC ISO-8601（選填）
     * @param page            0-based 頁碼（預設 0）
     * @param size            每頁筆數（預設 20，最大 100）
     * @return 分頁去敏稽核清單回應載體
     */
    @Operation(
            summary = "分頁檢索去敏稽核紀錄清單",
            description = "依 traceId、策略、通道、處置動作、機敏分類與 UTC 時間區間分頁檢索非放行掃描稽核紀錄。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "檢索成功"),
            @ApiResponse(responseCode = "400", description = "分頁參數或時間區間不合法",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @GetMapping
    public AuditListedResource searchAudits(
            @Parameter(description = "外部請求追蹤識別碼（選填，精準比對）", example = "api-block-01")
            @RequestParam(required = false) String traceId,
            @Parameter(description = "套用防護策略識別碼（選填）", example = "policy-default-tw")
            @RequestParam(required = false) String policyId,
            @Parameter(description = "資料輸入管道（選填）", example = "AI_PROMPT")
            @RequestParam(required = false) ContentChannel channel,
            @Parameter(description = "最終處置動作（選填）", example = "BLOCK")
            @RequestParam(required = false) DispositionAction action,
            @Parameter(description = "命中機敏分類篩選（選填）", example = "TW_NATIONAL_ID")
            @RequestParam(required = false) SensitivityType sensitivityType,
            @Parameter(description = "掃描時間起點（UTC ISO-8601，含，選填）", example = "2026-01-01T00:00:00Z")
            @RequestParam(required = false) Instant from,
            @Parameter(description = "掃描時間終點（UTC ISO-8601，含，選填）", example = "2026-12-31T23:59:59Z")
            @RequestParam(required = false) Instant to,
            @Parameter(description = "0-based 分頁頁碼（預設 0）", example = "0")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "每頁筆數（預設 20，上限 100）", example = "20")
            @RequestParam(defaultValue = "20") int size
    ) {
        PolicyId parsedPolicyId = (policyId == null || policyId.isBlank()) ? null : new PolicyId(policyId);
        var searched = listUseCase.execute(new ListAuditQuery(
                traceId,
                parsedPolicyId,
                channel,
                action,
                sensitivityType,
                from,
                to,
                page,
                size
        ));
        return assembler.toListedResource(searched);
    }

    /**
     * 查詢多維度去敏稽核統計摘要（依處置動作、管道、機敏分類與偵測器來源彙總）。
     *
     * @param policyId 套用策略識別碼（選填）
     * @param channel  資料輸入管道（選填）
     * @param from     統計時間起點 UTC ISO-8601（選填）
     * @param to       統計時間終點 UTC ISO-8601（選填）
     * @return 去敏稽核統計摘要回應載體
     */
    @Operation(
            summary = "查詢去敏稽核多維度統計摘要",
            description = "彙整指定時間區間、策略或管道下的稽核事件數、阻斷／遮罩／告警分佈、機敏分類命中次數與偵測器命中次數。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "統計成功"),
            @ApiResponse(responseCode = "400", description = "時間區間不合法",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @GetMapping("/statistics")
    public AuditStatisticsRetrievedResource fetchStatistics(
            @Parameter(description = "套用防護策略識別碼（選填）", example = "policy-default-tw")
            @RequestParam(required = false) String policyId,
            @Parameter(description = "資料輸入管道（選填）", example = "TEXT")
            @RequestParam(required = false) ContentChannel channel,
            @Parameter(description = "統計時間起點（UTC ISO-8601，含，選填）", example = "2026-01-01T00:00:00Z")
            @RequestParam(required = false) Instant from,
            @Parameter(description = "統計時間終點（UTC ISO-8601，含，選填）", example = "2026-12-31T23:59:59Z")
            @RequestParam(required = false) Instant to
    ) {
        PolicyId parsedPolicyId = (policyId == null || policyId.isBlank()) ? null : new PolicyId(policyId);
        var stats = statisticsUseCase.execute(new GetAuditStatisticsQuery(parsedPolicyId, channel, from, to));
        return assembler.toStatisticsResource(stats);
    }

    /**
     * 依掃描檢查識別碼查詢單筆去敏稽核完整詳情與全部去敏命中明細。
     *
     * @param inspectionId 單次掃描檢查唯一識別碼
     * @return 單筆去敏稽核詳情回應載體
     */
    @Operation(
            summary = "查詢單筆去敏稽核詳情與命中明細",
            description = "依 inspectionId 取得單次非放行掃描主檔摘要與全部去敏命中明細（僅含已遮罩證據片段，零明文）。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查詢成功"),
            @ApiResponse(responseCode = "404", description = "查無指定掃描稽核紀錄",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @GetMapping("/{inspectionId}")
    public AuditRetrievedResource fetchAuditDetail(
            @Parameter(description = "單次掃描檢查唯一識別碼", example = "insp-12345678")
            @PathVariable String inspectionId
    ) {
        var view = getUseCase.execute(new GetAuditQuery(new InspectionId(inspectionId)));
        return assembler.toRetrievedResource(view);
    }
}
