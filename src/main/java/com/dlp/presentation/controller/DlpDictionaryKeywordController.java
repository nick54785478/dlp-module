package com.dlp.presentation.controller;

import com.dlp.application.port.in.CreateDictionaryKeywordUseCase;
import com.dlp.application.port.in.DeleteDictionaryKeywordUseCase;
import com.dlp.application.port.in.GetDictionaryKeywordUseCase;
import com.dlp.application.port.in.ListDictionaryKeywordUseCase;
import com.dlp.application.port.in.UpdateDictionaryKeywordUseCase;
import com.dlp.application.shared.command.DeleteDictionaryKeywordCommand;
import com.dlp.application.shared.query.GetDictionaryKeywordQuery;
import com.dlp.application.shared.query.ListDictionaryKeywordQuery;
import com.dlp.application.shared.vo.DictionaryKeywordId;
import com.dlp.presentation.assembler.DictionaryKeywordResourceAssembler;
import com.dlp.presentation.resource.in.CreateDictionaryKeywordResource;
import com.dlp.presentation.resource.in.UpdateDictionaryKeywordResource;
import com.dlp.presentation.resource.out.DictionaryKeywordCreatedResource;
import com.dlp.presentation.resource.out.DictionaryKeywordListedResource;
import com.dlp.presentation.resource.out.DictionaryKeywordRetrievedResource;
import com.dlp.presentation.resource.out.DictionaryKeywordUpdatedResource;
import com.dlp.presentation.resource.out.ErrorOccurredResource;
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
 * L1 敏感詞典管理 HTTP 入口控制器（Presentation Layer）。
 * <p>
 * 提供企業機密等級標記、內部專案代號與黑名單詞彙之免重啟新增、更新、單筆查詢、複合檢索與刪除端點；
 * 所有寫入異動皆會持久化至 {@code dlp_dictionary_keyword} 並立即於背景重建 Aho-Corasick {@code Trie}
 * 執行無鎖原子熱重載。
 */
@Tag(name = "DLP 敏感詞典管理", description = "管理 Aho-Corasick L1 敏感詞彙與風險分數，異動後無鎖熱重載免重啟生效")
@RestController
@RequestMapping("/api/v1/dlp/dictionary-keywords")
public class DlpDictionaryKeywordController {

    private final CreateDictionaryKeywordUseCase createUseCase;
    private final UpdateDictionaryKeywordUseCase updateUseCase;
    private final GetDictionaryKeywordUseCase getUseCase;
    private final ListDictionaryKeywordUseCase listUseCase;
    private final DeleteDictionaryKeywordUseCase deleteUseCase;
    private final DictionaryKeywordResourceAssembler assembler;

    /**
     * 建構 L1 敏感詞典管理控制器。
     *
     * @param createUseCase 新增敏感詞彙入站埠
     * @param updateUseCase 更新敏感詞彙入站埠
     * @param getUseCase    單筆敏感詞彙查詢入站埠
     * @param listUseCase   敏感詞典清單檢索入站埠
     * @param deleteUseCase 刪除自訂敏感詞彙入站埠
     * @param assembler     敏感詞典資源防腐組裝器
     */
    public DlpDictionaryKeywordController(
            CreateDictionaryKeywordUseCase createUseCase,
            UpdateDictionaryKeywordUseCase updateUseCase,
            GetDictionaryKeywordUseCase getUseCase,
            ListDictionaryKeywordUseCase listUseCase,
            DeleteDictionaryKeywordUseCase deleteUseCase,
            DictionaryKeywordResourceAssembler assembler
    ) {
        this.createUseCase = Objects.requireNonNull(createUseCase, "createUseCase must not be null");
        this.updateUseCase = Objects.requireNonNull(updateUseCase, "updateUseCase must not be null");
        this.getUseCase = Objects.requireNonNull(getUseCase, "getUseCase must not be null");
        this.listUseCase = Objects.requireNonNull(listUseCase, "listUseCase must not be null");
        this.deleteUseCase = Objects.requireNonNull(deleteUseCase, "deleteUseCase must not be null");
        this.assembler = Objects.requireNonNull(assembler, "assembler must not be null");
    }

    /**
     * 新增一筆自訂敏感詞彙並立即熱重載線上詞典快照。
     *
     * @param body 新增敏感詞彙請求載體
     * @return 建立完成回應載體
     */
    @Operation(summary = "新增自訂敏感詞彙", description = "驗證不分大小寫唯一性與分數合法後落盤並立即熱重載 Aho-Corasick 自動機。")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "敏感詞彙建立並熱重載成功"),
            @ApiResponse(responseCode = "400", description = "欄位驗證失敗或分數超出範圍",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "409", description = "相同詞彙（不分大小寫）已存在",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DictionaryKeywordCreatedResource registerKeyword(@Valid @RequestBody CreateDictionaryKeywordResource body) {
        var created = createUseCase.execute(assembler.toCreateCommand(body));
        return assembler.toCreatedResource(created);
    }

    /**
     * 更新既有敏感詞彙之分類、分數、說明或啟停狀態並立即熱重載。
     *
     * @param keywordId 敏感詞彙識別碼
     * @param body      更新請求載體
     * @return 更新完成回應載體
     */
    @Operation(summary = "更新既有敏感詞彙", description = "支援調整內建或自訂詞彙之分類、信心分數、說明或啟停狀態，異動後立即熱重載。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "敏感詞彙更新並熱重載成功"),
            @ApiResponse(responseCode = "400", description = "欄位驗證失敗或分數超出範圍",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "404", description = "查無指定敏感詞彙",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PutMapping("/{keywordId}")
    public DictionaryKeywordUpdatedResource modifyKeyword(
            @Parameter(description = "目標敏感詞彙識別碼", example = "dict-top-secret-zh")
            @PathVariable String keywordId,
            @Valid @RequestBody UpdateDictionaryKeywordResource body
    ) {
        var updated = updateUseCase.execute(assembler.toUpdateCommand(keywordId, body));
        return assembler.toUpdatedResource(updated);
    }

    /**
     * 查詢單筆敏感詞彙明細。
     *
     * @param keywordId 敏感詞彙識別碼
     * @return 單筆詞彙回應載體
     */
    @Operation(summary = "查詢單筆敏感詞彙", description = "依詞彙識別碼查詢敏感詞彙之分類、分數與啟停狀態。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查詢成功"),
            @ApiResponse(responseCode = "404", description = "查無指定敏感詞彙",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @GetMapping("/{keywordId}")
    public DictionaryKeywordRetrievedResource fetchKeyword(
            @Parameter(description = "敏感詞彙識別碼", example = "dict-top-secret-zh")
            @PathVariable String keywordId
    ) {
        var view = getUseCase.execute(new GetDictionaryKeywordQuery(new DictionaryKeywordId(keywordId)));
        return assembler.toRetrievedResource(view);
    }

    /**
     * 依啟用狀態、分類與關鍵字複合檢索敏感詞典清單。
     *
     * @param enabledOnly 是否僅查詢啟用中之詞彙
     * @param category    分類篩選（選填）
     * @param keyword     關鍵字模糊篩選（選填）
     * @return 敏感詞典清單回應載體
     */
    @Operation(summary = "檢索敏感詞典清單", description = "支援依啟用狀態、業務分類（CLASSIFICATION / PROJECT_CODE / BLACKLIST）與關鍵字篩選。")
    @ApiResponse(responseCode = "200", description = "檢索成功")
    @GetMapping
    public DictionaryKeywordListedResource searchKeywords(
            @Parameter(description = "是否僅查詢啟用中之詞彙", example = "true")
            @RequestParam(defaultValue = "false") boolean enabledOnly,
            @Parameter(description = "詞彙業務分類篩選（選填）", example = "PROJECT_CODE")
            @RequestParam(required = false) String category,
            @Parameter(description = "詞彙或說明模糊篩選關鍵字（選填）", example = "機密")
            @RequestParam(required = false) String keyword
    ) {
        var searched = listUseCase.execute(new ListDictionaryKeywordQuery(enabledOnly, category, keyword));
        return assembler.toListedResource(searched);
    }

    /**
     * 刪除自訂敏感詞彙並立即熱重載線上詞典快照（內建詞彙禁止硬刪除）。
     *
     * @param keywordId 敏感詞彙識別碼
     */
    @Operation(summary = "刪除自訂敏感詞彙", description = "刪除自訂敏感詞彙並立即重建自動機熱重載；系統內建詞彙禁止硬刪除（請改以 PUT 停用）。")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "自訂敏感詞彙刪除並熱重載成功"),
            @ApiResponse(responseCode = "400", description = "嘗試刪除系統預載之內建詞彙",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "404", description = "查無指定敏感詞彙",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @DeleteMapping("/{keywordId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeKeyword(
            @Parameter(description = "欲刪除之自訂敏感詞彙識別碼", example = "dict-12345678")
            @PathVariable String keywordId
    ) {
        deleteUseCase.execute(new DeleteDictionaryKeywordCommand(new DictionaryKeywordId(keywordId)));
    }
}
