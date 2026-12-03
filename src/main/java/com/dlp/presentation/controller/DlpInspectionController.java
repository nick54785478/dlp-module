package com.dlp.presentation.controller;

import com.dlp.application.port.in.InspectTextUseCase;
import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.dto.InspectionGottenResult;
import com.dlp.presentation.assembler.InspectionResourceAssembler;
import com.dlp.presentation.resource.in.InspectTextResource;
import com.dlp.presentation.resource.out.ErrorOccurredResource;
import com.dlp.presentation.resource.out.TextInspectedResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Objects;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
    private final InspectionResourceAssembler assembler;

    /**
     * 建構掃描表現層控制器。
     *
     * @param inspectTextUseCase 純文字掃描入站埠
     * @param assembler          掃描資源防腐組裝器
     */
    public DlpInspectionController(
            InspectTextUseCase inspectTextUseCase,
            InspectionResourceAssembler assembler
    ) {
        this.inspectTextUseCase = Objects.requireNonNull(inspectTextUseCase, "inspectTextUseCase must not be null");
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
        InspectionGottenResult result = inspectTextUseCase.execute(command);
        return ResponseEntity.ok(assembler.toInspectedResource(result));
    }
}
