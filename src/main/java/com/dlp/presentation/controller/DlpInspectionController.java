package com.dlp.presentation.controller;

import com.dlp.application.port.in.InspectDocumentUseCase;
import com.dlp.application.port.in.InspectTextUseCase;
import com.dlp.application.shared.command.InspectDocumentCommand;
import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.dto.DocumentInspectedResult;
import com.dlp.application.shared.dto.TextInspectedResult;
import com.dlp.application.shared.exception.DocumentExtractionException;
import com.dlp.application.shared.exception.DocumentExtractionException.Reason;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.presentation.assembler.InspectionResourceAssembler;
import com.dlp.presentation.resource.in.InspectTextResource;
import com.dlp.presentation.resource.out.DocumentInspectedResource;
import com.dlp.presentation.resource.out.ErrorOccurredResource;
import com.dlp.presentation.resource.out.TextInspectedResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.Objects;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * DLP 機敏資料掃描表現層控制器（Presentation Inbound Adapter）。
 * <p>
 * 提供純文字機敏資料掃描與即時遮罩／阻斷驗證端點，透過 {@link InspectionResourceAssembler}
 * 進行防腐轉換後呼叫 {@link InspectTextUseCase}。
 */
@Tag(name = "DLP 掃描檢查", description = "提供純文字與結構化內容之機敏資料分層偵測、遮罩與阻斷處置介面")
@RestController
@RequestMapping("/api/v1/dlp/inspections")
public class DlpInspectionController {

    private final InspectTextUseCase inspectTextUseCase;
    private final InspectDocumentUseCase inspectDocumentUseCase;
    private final InspectionResourceAssembler assembler;

    /**
     * 建構掃描表現層控制器。
     *
     * @param inspectTextUseCase     純文字掃描入站埠
     * @param inspectDocumentUseCase 文件檔案掃描入站埠
     * @param assembler              掃描資源防腐組裝器
     */
    public DlpInspectionController(
            InspectTextUseCase inspectTextUseCase,
            InspectDocumentUseCase inspectDocumentUseCase,
            InspectionResourceAssembler assembler
    ) {
        this.inspectTextUseCase = Objects.requireNonNull(inspectTextUseCase, "inspectTextUseCase must not be null");
        this.inspectDocumentUseCase = Objects.requireNonNull(
                inspectDocumentUseCase, "inspectDocumentUseCase must not be null");
        this.assembler = Objects.requireNonNull(assembler, "assembler must not be null");
    }

    /**
     * 執行純文字機敏資料掃描。
     *
     * @param request 純文字掃描請求載體
     * @return 掃描處置結果與去敏明細回應載體
     */
    @Operation(
            summary = "執行純文字機敏資料掃描",
            description = "依指定或預設防護策略執行 L1 結構化規則校驗與上下文評分，並依風險閾值回傳 ALLOW、AUDIT、MASK、DELEGATE_ENCRYPT 或 BLOCK 結果；非放行事件會同步寫入去敏稽核紀錄。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "掃描執行完成並回傳處置結果"),
            @ApiResponse(responseCode = "400", description = "請求參數驗證失敗或 JSON 格式錯誤",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "404", description = "指定之防護策略識別碼不存在",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "501", description = "策略要求 DELEGATE_ENCRYPT 但尚未配置外部 KMS 適配器",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PostMapping("/text")
    public ResponseEntity<TextInspectedResource> inspectText(@Valid @RequestBody InspectTextResource request) {
        InspectTextCommand command = assembler.toCommand(request);
        TextInspectedResult result = inspectTextUseCase.execute(command);
        return ResponseEntity.ok(assembler.toInspectedResource(result));
    }

    /**
     * 執行文件檔案上傳機敏資料掃描（支援 PDF、Office、Email、純文字與 ZIP 壓縮檔）。
     *
     * @param file            上傳之待檢檔案
     * @param policyId        指定防護策略識別碼（選填，未填則套用預設策略）
     * @param channel         資料輸入管道（選填，預設 {@code DOCUMENT}）
     * @param enableL2AiCheck 是否允許啟用 L2 本地 AI 進階辨識（選填，預設 {@code false}）
     * @param traceId         外部請求追蹤識別碼（選填）
     * @return 文件檔案掃描處置結果與真實 MIME 類型回應載體
     */
    @Operation(
            summary = "執行文件檔案機敏資料掃描",
            description = "接收 multipart/form-data 檔案上傳，透過 Apache Tika 依 Magic Bytes 辨識真實 MIME 類型並抽取純文字（內建單檔大小、壓縮遞迴深度與 ZIP Bomb 安全防護），接著執行完整分層偵測與去敏稽核。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "檔案掃描完成並回傳處置結果"),
            @ApiResponse(responseCode = "400", description = "上傳檔案為空或請求參數不合法",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "404", description = "指定之防護策略識別碼不存在",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "413", description = "上傳檔案體積超過系統安全上限",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "422", description = "觸發 ZIP Bomb／壓縮深度防護或檔案損毀無法解析",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "501", description = "策略要求 DELEGATE_ENCRYPT 但尚未配置外部 KMS 適配器",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PostMapping(value = "/document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentInspectedResource> inspectDocument(
            @Parameter(description = "待掃描之文件或壓縮檔案", required = true)
            @RequestPart("file") MultipartFile file,
            @Parameter(description = "指定套用之防護策略識別碼（選填，未填套用預設策略）", example = "policy-default-tw")
            @RequestParam(required = false) String policyId,
            @Parameter(description = "資料輸入管道（選填，預設 DOCUMENT）", example = "DOCUMENT")
            @RequestParam(required = false) ContentChannel channel,
            @Parameter(description = "是否啟用 L2 本地 AI 進階辨識（選填，預設 false）", example = "false")
            @RequestParam(required = false) Boolean enableL2AiCheck,
            @Parameter(description = "外部請求追蹤識別碼（選填）", example = "doc-trace-001")
            @RequestParam(required = false) String traceId
    ) {
        if (file == null || file.isEmpty()) {
            throw new DocumentExtractionException(Reason.EMPTY_DOCUMENT, "Uploaded file must not be empty");
        }
        byte[] rawBytes;
        try {
            rawBytes = file.getBytes();
        } catch (IOException ex) {
            throw new DocumentExtractionException(
                    Reason.EXTRACTION_FAILED,
                    "Failed to read uploaded file bytes: " + ex.getMessage(),
                    ex
            );
        }
        String originalFilename = file.getOriginalFilename();
        InspectDocumentCommand command = assembler.toDocumentCommand(
                originalFilename,
                rawBytes,
                policyId,
                channel,
                enableL2AiCheck,
                traceId
        );
        DocumentInspectedResult result = inspectDocumentUseCase.execute(command);
        return ResponseEntity.ok(assembler.toDocumentInspectedResource(result));
    }
}
