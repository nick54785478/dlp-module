package com.dlp.presentation.controller;

import com.dlp.application.port.in.CreatePatternRuleUseCase;
import com.dlp.application.port.in.GetPatternRuleUseCase;
import com.dlp.application.port.in.ListPatternRuleUseCase;
import com.dlp.application.port.in.ListPatternValidatorUseCase;
import com.dlp.application.port.in.UpdatePatternRuleUseCase;
import com.dlp.application.shared.query.GetPatternRuleQuery;
import com.dlp.application.shared.query.ListPatternRuleQuery;
import com.dlp.application.shared.vo.RuleId;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.presentation.assembler.PatternRuleResourceAssembler;
import com.dlp.presentation.resource.in.CreatePatternRuleResource;
import com.dlp.presentation.resource.in.UpdatePatternRuleResource;
import com.dlp.presentation.resource.out.ErrorOccurredResource;
import com.dlp.presentation.resource.out.PatternRuleCreatedResource;
import com.dlp.presentation.resource.out.PatternRuleListedResource;
import com.dlp.presentation.resource.out.PatternRuleRetrievedResource;
import com.dlp.presentation.resource.out.PatternRuleUpdatedResource;
import com.dlp.presentation.resource.out.PatternValidatorListedResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * L1 正則偵測規則庫與開放式驗證器管理 HTTP 入口控制器（Presentation Layer）。
 * <p>
 * 提供維運人員免發版管理全域 L1 正則規則之新增、異動、單筆檢視、複合檢索與可用驗證器探索端點；
 * 所有寫入異動皆會先經 Google RE2/J 語法預檢與動態 {@code validatorConfig} 參數檢核，
 * 寫入資料庫後立即熱重載至記憶體快照生效。
 */
@Tag(name = "DLP 正則規則庫管理", description = "管理內建與自訂 L1 正則偵測規則（支援參數化通用驗證器、外掛策略與零停機熱重載）")
@RestController
@RequestMapping("/api/v1/dlp/pattern-rules")
public class DlpPatternRuleController {

    private final CreatePatternRuleUseCase createUseCase;
    private final UpdatePatternRuleUseCase updateUseCase;
    private final GetPatternRuleUseCase getUseCase;
    private final ListPatternRuleUseCase listUseCase;
    private final ListPatternValidatorUseCase listValidatorUseCase;
    private final PatternRuleResourceAssembler assembler;

    /**
     * 建構 L1 正則偵測規則管理控制器。
     *
     * @param createUseCase        建立正則規則入站埠
     * @param updateUseCase        更新正則規則入站埠
     * @param getUseCase           單筆正則規則查詢入站埠
     * @param listUseCase          正則規則清單檢索入站埠
     * @param listValidatorUseCase 可用驗證器清單查詢入站埠
     * @param assembler            正則規則資源防腐組裝器
     */
    public DlpPatternRuleController(
            CreatePatternRuleUseCase createUseCase,
            UpdatePatternRuleUseCase updateUseCase,
            GetPatternRuleUseCase getUseCase,
            ListPatternRuleUseCase listUseCase,
            ListPatternValidatorUseCase listValidatorUseCase,
            PatternRuleResourceAssembler assembler
    ) {
        this.createUseCase = Objects.requireNonNull(createUseCase, "createUseCase must not be null");
        this.updateUseCase = Objects.requireNonNull(updateUseCase, "updateUseCase must not be null");
        this.getUseCase = Objects.requireNonNull(getUseCase, "getUseCase must not be null");
        this.listUseCase = Objects.requireNonNull(listUseCase, "listUseCase must not be null");
        this.listValidatorUseCase = Objects.requireNonNull(
                listValidatorUseCase, "listValidatorUseCase must not be null");
        this.assembler = Objects.requireNonNull(assembler, "assembler must not be null");
    }

    /**
     * 動態查詢系統目前所有已註冊之開放式驗證器（含參數化通用引擎與宿主外掛）。
     *
     * @return 可用驗證器清單回應載體
     */
    @Operation(summary = "查詢系統所有已註冊之開放式驗證器", description = "動態回傳內建參數化驗證器（WEIGHTED_MODULO、MOD97_IBAN、CIDR_MATCH、SHANNON_ENTROPY、LUHN 等）及外掛 Bean 之代碼與設定說明。")
    @ApiResponse(responseCode = "200", description = "查詢成功")
    @GetMapping("/validators")
    public PatternValidatorListedResource listAvailableValidators() {
        return assembler.toValidatorListedResource(listValidatorUseCase.execute());
    }

    /**
     * 新增一筆自訂 L1 正則偵測規則並即時熱重載生效。
     */
    @Operation(summary = "建立新的自訂 L1 正則規則", description = "寫入前先以 RE2/J 預檢語法並驗證開放式 validatorType 與 validatorConfig，成功後自動熱重載至掃描引擎快照。")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "正則規則建立並熱重載成功"),
            @ApiResponse(responseCode = "400", description = "欄位驗證失敗、RE2/J 語法非法、驗證器不存在或 validatorConfig 格式錯誤",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "409", description = "業務規則代碼 ruleCode 已存在",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PatternRuleCreatedResource registerPatternRule(@Valid @RequestBody CreatePatternRuleResource body) {
        var created = createUseCase.execute(assembler.toCreateCommand(body));
        return assembler.toCreatedResource(created);
    }

    /**
     * 更新既有 L1 正則偵測規則並即時熱重載。
     */
    @Operation(summary = "更新既有 L1 正則規則", description = "調整正則樣式、開放式驗證器與參數、三段評分、上下文關鍵字或啟停狀態，異動後立即熱重載生效。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "正則規則更新並熱重載成功"),
            @ApiResponse(responseCode = "400", description = "欄位驗證失敗、RE2/J 語法或 validatorConfig 不合法",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "404", description = "查無指定正則規則",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PutMapping("/{ruleId}")
    public PatternRuleUpdatedResource modifyPatternRule(
            @Parameter(description = "目標正則規則識別碼", example = "pattern-tw-national-id")
            @PathVariable String ruleId,
            @Valid @RequestBody UpdatePatternRuleResource body
    ) {
        var updated = updateUseCase.execute(assembler.toUpdateCommand(ruleId, body));
        return assembler.toUpdatedResource(updated);
    }

    /**
     * 依規則識別碼取得單筆正則偵測規則。
     */
    @Operation(summary = "查詢單筆 L1 正則規則", description = "依規則識別碼取得正則樣式、驗證器設定與三段評分明細。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查詢成功"),
            @ApiResponse(responseCode = "404", description = "查無指定正則規則",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @GetMapping("/{ruleId}")
    public PatternRuleRetrievedResource fetchPatternRule(
            @Parameter(description = "正則規則識別碼", example = "pattern-tw-national-id")
            @PathVariable String ruleId
    ) {
        var view = getUseCase.execute(new GetPatternRuleQuery(new RuleId(ruleId)));
        return assembler.toRetrievedResource(view);
    }

    /**
     * 依啟用旗標、區域標籤、機敏大類與關鍵字複合檢索 L1 正則規則清單。
     */
    @Operation(summary = "檢索 L1 正則規則清單", description = "支援依啟用狀態、區域標籤（TW/JP/EU/GLOBAL）、機敏大類與關鍵字篩選內建與自訂正則規則。")
    @ApiResponse(responseCode = "200", description = "檢索成功")
    @GetMapping
    public PatternRuleListedResource searchPatternRules(
            @Parameter(description = "是否僅查詢啟用中之規則", example = "true")
            @RequestParam(defaultValue = "false") boolean enabledOnly,
            @Parameter(description = "區域標籤篩選（選填，例如 TW、JP、GLOBAL）", example = "GLOBAL")
            @RequestParam(required = false) String region,
            @Parameter(description = "機敏資料大類篩選（選填，例如 API_KEY）", example = "API_KEY")
            @RequestParam(required = false) SensitivityType sensitivityType,
            @Parameter(description = "規則代碼或分類關鍵字（選填）", example = "STRIPE")
            @RequestParam(required = false) String keyword
    ) {
        var searched = listUseCase.execute(new ListPatternRuleQuery(enabledOnly, region, sensitivityType, keyword));
        return assembler.toListedResource(searched);
    }
}
