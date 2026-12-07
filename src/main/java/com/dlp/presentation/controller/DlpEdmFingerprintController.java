package com.dlp.presentation.controller;

import com.dlp.application.port.in.CreateEdmFingerprintUseCase;
import com.dlp.application.port.in.DeleteEdmFingerprintUseCase;
import com.dlp.application.port.in.GetEdmFingerprintUseCase;
import com.dlp.application.port.in.ImportEdmFingerprintUseCase;
import com.dlp.application.port.in.ListEdmFingerprintUseCase;
import com.dlp.application.port.in.UpdateEdmFingerprintUseCase;
import com.dlp.application.shared.command.DeleteEdmFingerprintCommand;
import com.dlp.application.shared.query.GetEdmFingerprintQuery;
import com.dlp.application.shared.query.ListEdmFingerprintQuery;
import com.dlp.application.shared.vo.EdmFingerprintId;
import com.dlp.presentation.assembler.EdmFingerprintResourceAssembler;
import com.dlp.presentation.resource.in.CreateEdmFingerprintResource;
import com.dlp.presentation.resource.in.ImportEdmFingerprintResource;
import com.dlp.presentation.resource.in.UpdateEdmFingerprintResource;
import com.dlp.presentation.resource.out.EdmFingerprintCreatedResource;
import com.dlp.presentation.resource.out.EdmFingerprintImportedResource;
import com.dlp.presentation.resource.out.EdmFingerprintListedResource;
import com.dlp.presentation.resource.out.EdmFingerprintRetrievedResource;
import com.dlp.presentation.resource.out.EdmFingerprintUpdatedResource;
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
 * L1 企業精準名單（EDM）指紋庫管理 HTTP 入口控制器（Presentation Layer）。
 * <p>
 * 嚴守零明文落盤原則（Zero-Plaintext DB，免 KMS、免還原）：提供 64 碼 Salted SHA-256 指紋之
 * 單筆註冊、批次匯入、啟停與中繼資料更新、單筆查詢、分頁條件檢索與刪除端點；
 * 所有寫入異動皆持久化至 {@code dlp_edm_fingerprint} 並立即無鎖重建線上 {@code BloomFilter} 快照。
 */
@Tag(name = "DLP 企業精準名單管理 (EDM)", description = "零明文管理 EDM Salted SHA-256 指紋庫，異動後無鎖熱重載 BloomFilter 免重啟生效")
@RestController
@RequestMapping("/api/v1/dlp/edm-fingerprints")
public class DlpEdmFingerprintController {

    private final CreateEdmFingerprintUseCase createUseCase;
    private final ImportEdmFingerprintUseCase importUseCase;
    private final UpdateEdmFingerprintUseCase updateUseCase;
    private final GetEdmFingerprintUseCase getUseCase;
    private final ListEdmFingerprintUseCase listUseCase;
    private final DeleteEdmFingerprintUseCase deleteUseCase;
    private final EdmFingerprintResourceAssembler assembler;

    /**
     * 建構 L1 EDM 指紋庫管理控制器。
     *
     * @param createUseCase 新增單筆指紋入站埠
     * @param importUseCase 批次匯入指紋入站埠
     * @param updateUseCase 更新指紋中繼資料入站埠
     * @param getUseCase    單筆指紋查詢入站埠
     * @param listUseCase   分頁條件檢索入站埠
     * @param deleteUseCase 刪除自訂指紋入站埠
     * @param assembler     表現層資源防腐組裝器
     */
    public DlpEdmFingerprintController(
            CreateEdmFingerprintUseCase createUseCase,
            ImportEdmFingerprintUseCase importUseCase,
            UpdateEdmFingerprintUseCase updateUseCase,
            GetEdmFingerprintUseCase getUseCase,
            ListEdmFingerprintUseCase listUseCase,
            DeleteEdmFingerprintUseCase deleteUseCase,
            EdmFingerprintResourceAssembler assembler
    ) {
        this.createUseCase = Objects.requireNonNull(createUseCase, "createUseCase must not be null");
        this.importUseCase = Objects.requireNonNull(importUseCase, "importUseCase must not be null");
        this.updateUseCase = Objects.requireNonNull(updateUseCase, "updateUseCase must not be null");
        this.getUseCase = Objects.requireNonNull(getUseCase, "getUseCase must not be null");
        this.listUseCase = Objects.requireNonNull(listUseCase, "listUseCase must not be null");
        this.deleteUseCase = Objects.requireNonNull(deleteUseCase, "deleteUseCase must not be null");
        this.assembler = Objects.requireNonNull(assembler, "assembler must not be null");
    }

    /**
     * 新增單筆 EDM 指紋並立即熱重載線上 {@code BloomFilter} 快照。
     *
     * @param body 新增單筆指紋請求載體
     * @return 建立完成回應載體（不含明文）
     */
    @Operation(summary = "新增單筆 EDM 指紋", description = "接受 64 碼預先雜湊指紋（或於開啟 allow-raw-import 時即刻單向雜湊 rawValue），落盤並立即熱重載 BloomFilter。")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "EDM 指紋建立並熱重載成功"),
            @ApiResponse(responseCode = "400", description = "格式不合法、未提供有效欄位或未開放 rawValue 匯入",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "409", description = "相同 64 碼指紋已存在",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EdmFingerprintCreatedResource registerFingerprint(@Valid @RequestBody CreateEdmFingerprintResource body) {
        var created = createUseCase.execute(assembler.toCreateCommand(body));
        return assembler.toCreatedResource(created);
    }

    /**
     * 批次匯入多筆 EDM 指紋並於整批落盤後觸發單次無鎖熱重載。
     *
     * @param body 批次匯入請求載體
     * @return 批次匯入統計回應載體
     */
    @Operation(summary = "批次匯入 EDM 指紋", description = "供 CRM／HR 或上游系統大量同步零明文指紋（單批上限 5000 筆），整批完成後觸發單次無鎖熱重載。")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "批次匯入與熱重載成功"),
            @ApiResponse(responseCode = "400", description = "批次清單為空、超量或條目格式不合法",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "409", description = "skipDuplicates=false 且遇到重複指紋",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PostMapping("/batch")
    @ResponseStatus(HttpStatus.CREATED)
    public EdmFingerprintImportedResource importFingerprints(@Valid @RequestBody ImportEdmFingerprintResource body) {
        var imported = importUseCase.execute(assembler.toImportCommand(body));
        return assembler.toImportedResource(imported);
    }

    /**
     * 更新既有 EDM 指紋之資料集分類、外部識別鍵、去敏提示、備註與啟停狀態並立即熱重載。
     *
     * @param fingerprintId 指紋識別碼
     * @param body          更新請求載體
     * @return 更新完成回應載體
     */
    @Operation(summary = "更新 EDM 指紋中繼資料與啟停狀態", description = "調整資料集分類、外部識別鍵、去敏提示、備註或啟停狀態（指紋雜湊本體不可變），異動後立即熱重載。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "更新並熱重載成功"),
            @ApiResponse(responseCode = "400", description = "欄位驗證失敗",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "404", description = "查無指定 EDM 指紋",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @PutMapping("/{fingerprintId}")
    public EdmFingerprintUpdatedResource modifyFingerprint(
            @Parameter(description = "目標 EDM 指紋識別碼", example = "edm-12345678")
            @PathVariable String fingerprintId,
            @Valid @RequestBody UpdateEdmFingerprintResource body
    ) {
        var updated = updateUseCase.execute(assembler.toUpdateCommand(fingerprintId, body));
        return assembler.toUpdatedResource(updated);
    }

    /**
     * 查詢單筆 EDM 指紋明細。
     *
     * @param fingerprintId 指紋識別碼
     * @return 單筆指紋明細回應載體
     */
    @Operation(summary = "查詢單筆 EDM 指紋", description = "依指紋識別碼查詢 64 碼雜湊指紋、資料集分類、去敏提示與啟停狀態。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查詢成功"),
            @ApiResponse(responseCode = "404", description = "查無指定 EDM 指紋",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @GetMapping("/{fingerprintId}")
    public EdmFingerprintRetrievedResource fetchFingerprint(
            @Parameter(description = "EDM 指紋識別碼", example = "edm-12345678")
            @PathVariable String fingerprintId
    ) {
        var view = getUseCase.execute(new GetEdmFingerprintQuery(new EdmFingerprintId(fingerprintId)));
        return assembler.toRetrievedResource(view);
    }

    /**
     * 依啟用狀態、資料集分類與關鍵字分頁檢索 EDM 指紋庫。
     *
     * @param enabledOnly 是否僅查詢啟用中之指紋
     * @param datasetName 名單資料集分類篩選（選填）
     * @param keyword     模糊篩選關鍵字（比對指紋前綴、資料集、外部識別鍵、去敏提示或備註）
     * @param page        分頁頁碼（從 0 開始，預設 0）
     * @param size        每頁筆數（預設 20，最大 200）
     * @return 分頁檢索回應載體
     */
    @Operation(summary = "分頁檢索 EDM 指紋庫", description = "支援依啟用狀態、資料集分類（如 VIP_CUSTOMERS）與關鍵字分頁檢索零明文指紋條目。")
    @ApiResponse(responseCode = "200", description = "檢索成功")
    @GetMapping
    public EdmFingerprintListedResource searchFingerprints(
            @Parameter(description = "是否僅查詢啟用中之指紋", example = "true")
            @RequestParam(defaultValue = "false") boolean enabledOnly,
            @Parameter(description = "名單資料集分類篩選（選填）", example = "VIP_CUSTOMERS")
            @RequestParam(required = false) String datasetName,
            @Parameter(description = "模糊篩選關鍵字（選填）", example = "CRM-VIP")
            @RequestParam(required = false) String keyword,
            @Parameter(description = "頁碼（從 0 開始）", example = "0")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "每頁筆數（預設 20，上限 200）", example = "20")
            @RequestParam(defaultValue = "20") int size
    ) {
        var searched = listUseCase.execute(new ListEdmFingerprintQuery(enabledOnly, datasetName, keyword, page, size));
        return assembler.toListedResource(searched);
    }

    /**
     * 刪除自訂 EDM 指紋並立即熱重載線上快照（系統預載種子條目禁止硬刪除）。
     *
     * @param fingerprintId 欲刪除之自訂指紋識別碼
     */
    @Operation(summary = "刪除自訂 EDM 指紋", description = "刪除自訂 EDM 指紋並立即無鎖重建 BloomFilter；系統預載種子條目禁止硬刪除（請改以 PUT 停用）。")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "自訂指紋刪除並熱重載成功"),
            @ApiResponse(responseCode = "400", description = "嘗試刪除系統預載種子指紋",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class))),
            @ApiResponse(responseCode = "404", description = "查無指定 EDM 指紋",
                    content = @Content(schema = @Schema(implementation = ErrorOccurredResource.class)))
    })
    @DeleteMapping("/{fingerprintId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeFingerprint(
            @Parameter(description = "欲刪除之自訂 EDM 指紋識別碼", example = "edm-12345678")
            @PathVariable String fingerprintId
    ) {
        deleteUseCase.execute(new DeleteEdmFingerprintCommand(new EdmFingerprintId(fingerprintId)));
    }
}
