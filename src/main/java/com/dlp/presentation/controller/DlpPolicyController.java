package com.dlp.presentation.controller;

import com.dlp.application.port.in.CreatePolicyUseCase;
import com.dlp.application.port.in.DeletePolicyRuleUseCase;
import com.dlp.application.port.in.GetPolicyUseCase;
import com.dlp.application.port.in.ListPolicyRuleUseCase;
import com.dlp.application.port.in.ListPolicyUseCase;
import com.dlp.application.port.in.UpdatePolicyUseCase;
import com.dlp.application.port.in.UpsertPolicyRuleUseCase;
import com.dlp.application.shared.command.DeletePolicyRuleCommand;
import com.dlp.application.shared.query.GetPolicyQuery;
import com.dlp.application.shared.query.ListPolicyQuery;
import com.dlp.application.shared.query.ListPolicyRuleQuery;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.presentation.assembler.PolicyResourceAssembler;
import com.dlp.presentation.assembler.PolicyRuleResourceAssembler;
import com.dlp.presentation.resource.in.CreatePolicyResource;
import com.dlp.presentation.resource.in.UpdatePolicyResource;
import com.dlp.presentation.resource.in.UpsertPolicyRuleResource;
import com.dlp.presentation.resource.out.ErrorOccurredResource;
import com.dlp.presentation.resource.out.PolicyCreatedResource;
import com.dlp.presentation.resource.out.PolicyListedResource;
import com.dlp.presentation.resource.out.PolicyRetrievedResource;
import com.dlp.presentation.resource.out.PolicyRuleListedResource;
import com.dlp.presentation.resource.out.PolicyRuleUpsertedResource;
import com.dlp.presentation.resource.out.PolicyUpdatedResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * 防護策略管理 HTTP 入口控制器。
 * <p>
 * 提供防護策略之新增、異動、單筆檢視與條件檢索端點，透過 {@link PolicyResourceAssembler}
 * 隔離外部載體與應用層契約。
 */
@Tag(name = "DLP 防護策略管理", description = "管理各管道適用之機敏資料偵測分類、三段風險門檻與遮罩模式")
@RestController
@RequestMapping("/api/v1/dlp/policies")
public class DlpPolicyController {

    private final CreatePolicyUseCase createUseCase;
    private final UpdatePolicyUseCase updateUseCase;
    private final GetPolicyUseCase getUseCase;
    private final ListPolicyUseCase listUseCase;
    private final UpsertPolicyRuleUseCase upsertPolicyRuleUseCase;
    private final ListPolicyRuleUseCase listPolicyRuleUseCase;
    private final DeletePolicyRuleUseCase deletePolicyRuleUseCase;
    private final PolicyResourceAssembler assembler;
    private final PolicyRuleResourceAssembler policyRuleAssembler;

    /**
     * 建構防護策略管理控制器。
     *
     * @param createUseCase           建立策略入站埠
     * @param updateUseCase           更新策略入站埠
     * @param getUseCase              單筆策略查詢入站埠
     * @param listUseCase             策略清單檢索入站埠
     * @param upsertPolicyRuleUseCase 策略級規則覆寫新增／更新入站埠
     * @param listPolicyRuleUseCase   策略級規則覆寫清單查詢入站埠
     * @param deletePolicyRuleUseCase 策略級規則覆寫刪除入站埠
     * @param assembler               策略資源防腐組裝器
     * @param policyRuleAssembler     策略規則覆寫資源防腐組裝器
     */
    public DlpPolicyController(
            CreatePolicyUseCase createUseCase,
            UpdatePolicyUseCase updateUseCase,
            GetPolicyUseCase getUseCase,
            ListPolicyUseCase listUseCase,
            UpsertPolicyRuleUseCase upsertPolicyRuleUseCase,
            ListPolicyRuleUseCase listPolicyRuleUseCase,
            DeletePolicyRuleUseCase deletePolicyRuleUseCase,
            PolicyResourceAssembler assembler,
            PolicyRuleResourceAssembler policyRuleAssembler
    ) {
        this.createUseCase = createUseCase;
        this.updateUseCase = updateUseCase;
        this.getUseCase = getUseCase;
        this.listUseCase = listUseCase;
        this.upsertPolicyRuleUseCase = upsertPolicyRuleUseCase;
        this.listPolicyRuleUseCase = listPolicyRuleUseCase;
        this.deletePolicyRuleUseCase = deletePolicyRuleUseCase;
        this.assembler = assembler;
        this.policyRuleAssembler = policyRuleAssembler;
    }

    /**
     * 新增一筆 DLP 防護策略。
     *
     * @param body 建立策略請求載體
     * @return 建立完成回應載體
     */
    @Operation(summary = "建立新的 DLP 防護策略", description = "驗證名稱唯一性與三段風險門檻遞增關係後建立新策略。")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "防護策略建立成功"),
            @ApiResponse(responseCode = "400", description = "欄位驗證失敗或風險門檻順序非法",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "409", description = "防護策略名稱已存在",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PolicyCreatedResource registerPolicy(@Valid @RequestBody CreatePolicyResource body) {
        var created = createUseCase.execute(assembler.toCreateCommand(body));
        return assembler.toCreatedResource(created);
    }

    /**
     * 更新指定識別碼之 DLP 防護策略。
     *
     * @param policyId 策略識別碼
     * @param body     更新策略請求載體
     * @return 更新完成回應載體
     */
    @Operation(summary = "更新既有的 DLP 防護策略", description = "依路徑指定之策略識別碼更新啟用狀態、偵測分類、門檻與處置設定。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "防護策略更新成功"),
            @ApiResponse(responseCode = "400", description = "欄位驗證失敗或風險門檻順序非法",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "404", description = "查無指定防護策略",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "409", description = "更新後的策略名稱與既有策略重複",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PutMapping("/{policyId}")
    public PolicyUpdatedResource modifyPolicy(
            @Parameter(description = "目標防護策略識別碼", example = "policy-default-tw")
            @PathVariable String policyId,
            @Valid @RequestBody UpdatePolicyResource body
    ) {
        var updated = updateUseCase.execute(assembler.toUpdateCommand(policyId, body));
        return assembler.toUpdatedResource(updated);
    }

    /**
     * 依策略識別碼取得單一防護策略。
     *
     * @param policyId 策略識別碼
     * @return 單一策略回應載體
     */
    @Operation(summary = "查詢單一 DLP 防護策略", description = "依策略識別碼取得防護策略之完整唯讀設定。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查詢成功"),
            @ApiResponse(responseCode = "404", description = "查無指定防護策略",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @GetMapping("/{policyId}")
    public PolicyRetrievedResource fetchPolicy(
            @Parameter(description = "防護策略識別碼", example = "policy-default-tw")
            @PathVariable String policyId
    ) {
        var view = getUseCase.execute(new GetPolicyQuery(new PolicyId(policyId)));
        return assembler.toRetrievedResource(view);
    }

    /**
     * 依啟用旗標與關鍵字檢索防護策略清單。
     *
     * @param enabledOnly 是否僅檢索啟用中之策略
     * @param keyword     名稱或說明篩選關鍵字
     * @return 策略清單回應載體
     */
    @Operation(summary = "檢索 DLP 防護策略清單", description = "可依是否僅顯示啟用中策略及名稱／說明關鍵字篩選策略清單。")
    @ApiResponse(responseCode = "200", description = "檢索成功")
    @GetMapping
    public PolicyListedResource searchPolicies(
            @Parameter(description = "是否僅查詢啟用中之策略", example = "true")
            @RequestParam(defaultValue = "false") boolean enabledOnly,
            @Parameter(description = "策略名稱或說明關鍵字過濾條件（選填）", example = "台灣")
            @RequestParam(required = false) String keyword
    ) {
        var searched = listUseCase.execute(new ListPolicyQuery(enabledOnly, keyword));
        return assembler.toListedResource(searched);
    }

    /**
     * 新增或更新指定防護策略下特定機敏大類的策略級規則覆寫設定。
     *
     * @param policyId        目標防護策略識別碼
     * @param sensitivityType 欲覆寫之機敏資料大類
     * @param body            策略規則覆寫請求載體
     * @return 儲存完成回應載體
     */
    @Operation(
            summary = "新增或更新策略級規則覆寫",
            description = "針對指定策略下之單一機敏大類設定獨立三段分數、上下文關鍵字或單項停用，異動立即生效且不影響其他策略。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "策略規則覆寫儲存成功"),
            @ApiResponse(responseCode = "400", description = "欄位驗證失敗或分數超出 0.0 ~ 1.0",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "404", description = "查無指定防護策略",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PutMapping("/{policyId}/rules/{sensitivityType}")
    public PolicyRuleUpsertedResource upsertPolicyRule(
            @Parameter(description = "目標防護策略識別碼", example = "policy-default-tw")
            @PathVariable String policyId,
            @Parameter(description = "欲覆寫之機敏資料大類", example = "TW_UNIFIED_BUSINESS_NO")
            @PathVariable SensitivityType sensitivityType,
            @Valid @RequestBody UpsertPolicyRuleResource body
    ) {
        var saved = upsertPolicyRuleUseCase.execute(
                policyRuleAssembler.toUpsertCommand(policyId, sensitivityType, body));
        return policyRuleAssembler.toUpsertedResource(saved);
    }

    /**
     * 查詢指定防護策略目前設定的所有策略級規則覆寫明細。
     *
     * @param policyId 目標防護策略識別碼
     * @return 該策略之規則覆寫清單回應載體
     */
    @Operation(summary = "查詢指定策略之規則覆寫清單", description = "取得目標防護策略目前配置的所有機敏大類計分與關鍵字覆寫明細。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查詢成功"),
            @ApiResponse(responseCode = "404", description = "查無指定防護策略",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @GetMapping("/{policyId}/rules")
    public PolicyRuleListedResource listPolicyRules(
            @Parameter(description = "目標防護策略識別碼", example = "policy-default-tw")
            @PathVariable String policyId
    ) {
        var searched = listPolicyRuleUseCase.execute(new ListPolicyRuleQuery(new PolicyId(policyId)));
        return policyRuleAssembler.toListedResource(searched);
    }

    /**
     * 移除指定防護策略對特定機敏大類的規則覆寫設定，恢復沿用全域正則規則預設值。
     *
     * @param policyId        目標防護策略識別碼
     * @param sensitivityType 欲移除覆寫之機敏資料大類
     */
    @Operation(
            summary = "移除策略級規則覆寫",
            description = "刪除指定策略下特定機敏大類的覆寫設定，使其立即恢復沿用全域 dlp_pattern_rule 預設分數與關鍵字。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "策略規則覆寫移除成功"),
            @ApiResponse(responseCode = "404", description = "查無指定防護策略或該分類之覆寫設定",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @DeleteMapping("/{policyId}/rules/{sensitivityType}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePolicyRule(
            @Parameter(description = "目標防護策略識別碼", example = "policy-default-tw")
            @PathVariable String policyId,
            @Parameter(description = "欲移除覆寫之機敏資料大類", example = "TW_UNIFIED_BUSINESS_NO")
            @PathVariable SensitivityType sensitivityType
    ) {
        deletePolicyRuleUseCase.execute(new DeletePolicyRuleCommand(new PolicyId(policyId), sensitivityType));
    }
}
