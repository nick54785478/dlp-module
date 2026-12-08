package com.dlp.application.service;

import com.dlp.application.assembler.EdmFingerprintDtoAssembler;
import com.dlp.application.port.in.CreateEdmFingerprintUseCase;
import com.dlp.application.port.in.DeleteEdmFingerprintUseCase;
import com.dlp.application.port.in.ImportEdmFingerprintUseCase;
import com.dlp.application.port.in.UpdateEdmFingerprintUseCase;
import com.dlp.application.port.out.EdmFingerprintHasherPort;
import com.dlp.application.port.out.EdmFingerprintReloaderPort;
import com.dlp.application.port.out.EdmFingerprintRepositoryPort;
import com.dlp.application.shared.command.CreateEdmFingerprintCommand;
import com.dlp.application.shared.command.DeleteEdmFingerprintCommand;
import com.dlp.application.shared.command.ImportEdmFingerprintCommand;
import com.dlp.application.shared.command.ImportEdmFingerprintCommand.ImportEdmFingerprintItem;
import com.dlp.application.shared.command.SaveEdmFingerprintCommand;
import com.dlp.application.shared.command.UpdateEdmFingerprintCommand;
import com.dlp.application.shared.dto.EdmFingerprintCreatedResult;
import com.dlp.application.shared.dto.EdmFingerprintGottenResult;
import com.dlp.application.shared.dto.EdmFingerprintImportedResult;
import com.dlp.application.shared.dto.EdmFingerprintUpdatedResult;
import com.dlp.application.shared.exception.DuplicateEdmFingerprintException;
import com.dlp.application.shared.exception.EdmFingerprintNotFoundException;
import com.dlp.application.shared.vo.EdmFingerprintId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 企業精準名單（EDM）指紋庫寫入端應用服務（CQRS CommandService）。
 * <p>
 * 實作 {@link CreateEdmFingerprintUseCase}、{@link ImportEdmFingerprintUseCase}、
 * {@link UpdateEdmFingerprintUseCase} 與 {@link DeleteEdmFingerprintUseCase}：
 * <ol>
 *   <li>嚴守零明文落盤原則：僅允許 64 碼預先雜湊指紋，或於系統明確開啟 {@code allow-raw-import}
 *       時透過 {@link EdmFingerprintHasherPort} 即刻轉換為不可逆指紋與去敏提示，絕不落盤明文。</li>
 *   <li>保護系統啟動預載種子條目（{@code builtIn = true}），禁止硬刪除（應改以更新停用）。</li>
 *   <li>每次單筆或批次異動落盤後立即呼叫 {@link EdmFingerprintReloaderPort#reload(List)}
 *       進行無鎖原子熱重載，免重啟即刻生效。</li>
 * </ol>
 */
@Service
@Transactional
public class EdmFingerprintCommandService
    implements CreateEdmFingerprintUseCase,
    ImportEdmFingerprintUseCase,
    UpdateEdmFingerprintUseCase,
    DeleteEdmFingerprintUseCase {

    private static final int MAX_BATCH_IMPORT_SIZE = 5000;

    private final EdmFingerprintRepositoryPort repositoryPort;
    private final EdmFingerprintReloaderPort reloaderPort;
    private final EdmFingerprintHasherPort hasherPort;
    private final EdmFingerprintDtoAssembler dtoAssembler;

    /**
     * 建立 EDM 指紋庫寫入端服務。
     *
     * @param repositoryPort EDM 指紋持久化出站埠
     * @param reloaderPort   EDM 線上快照無鎖熱重載出站埠
     * @param hasherPort     EDM 指紋驗證與加鹽雜湊出站埠
     * @param dtoAssembler   EDM 指紋應用層資料組裝器
     */
    public EdmFingerprintCommandService(
        EdmFingerprintRepositoryPort repositoryPort,
        EdmFingerprintReloaderPort reloaderPort,
        EdmFingerprintHasherPort hasherPort,
        EdmFingerprintDtoAssembler dtoAssembler
    ) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
        this.reloaderPort = Objects.requireNonNull(reloaderPort, "reloaderPort must not be null");
        this.hasherPort = Objects.requireNonNull(hasherPort, "hasherPort must not be null");
        this.dtoAssembler = Objects.requireNonNull(dtoAssembler, "dtoAssembler must not be null");
    }

    /**
     * 新增單筆 EDM 指紋並立即觸發 {@code BloomFilter} 無鎖熱重載。
     *
     * @param command 新增指紋命令物件
     * @return 建立完成之指紋結果 DTO（不含明文）
     * @throws DuplicateEdmFingerprintException 當相同指紋已存在時拋出
     * @throws IllegalArgumentException         當未提供有效指紋／原值、未開放原值匯入或格式非法時拋出
     */
    @Override
    public EdmFingerprintCreatedResult execute(CreateEdmFingerprintCommand command) {
        // 1. 驗證必要參數並正規化資料集名稱（去空白並統一大寫，避免同資料集因大小寫分裂）
        Objects.requireNonNull(command, "command must not be null");
        String datasetName = requireNonBlank(command.datasetName(), "datasetName").toUpperCase(Locale.ROOT);

        // 2. 解析指紋輸入（嚴守零明文落盤：僅接受 64 碼預雜湊指紋，或於開啟 allow-raw-import 時即刻轉為加鹽 SHA-256 與不可逆去敏提示）
        ResolvedInput resolved = resolveFingerprintInput(
            command.fingerprintHash(),
            command.rawValue(),
            command.maskedHint()
        );

        // 3. 檢查指紋唯一性，防止重複寫入相同指紋（衝突時拋出領域/應用例外，由表現層映射為 HTTP 409）
        if (repositoryPort.existsByFingerprintHash(resolved.fingerprintHash())) {
            throw new DuplicateEdmFingerprintException(resolved.fingerprintHash());
        }

        // 4. 組裝待落盤之指紋寫入命令（配發 edm-UUID 識別碼，builtIn=false 表示使用者透過 API 自建，可於後續刪除）
        SaveEdmFingerprintCommand toSave = new SaveEdmFingerprintCommand(
            new EdmFingerprintId("edm-" + UUID.randomUUID()),
            resolved.fingerprintHash(),
            datasetName,
            normalizeOptional(command.externalRefId()),
            resolved.maskedHint(),
            normalizeDescription(command.description()),
            false,
            command.enabled(),
            Instant.now()
        );

        // 5. 寫入資料庫持久化，並以最新啟用清單觸發線上 BloomFilter 無鎖原子熱重載（免重啟即刻生效）
        repositoryPort.save(toSave);
        reloaderPort.reload(repositoryPort.findAllEnabled());
        return dtoAssembler.toCreatedResult(toSave);
    }

    /**
     * 批次匯入多筆 EDM 指紋並於整批完成後觸發單次無鎖熱重載。
     *
     * @param command 批次匯入命令物件
     * @return 批次匯入統計結果 DTO
     * @throws DuplicateEdmFingerprintException 當 {@code skipDuplicates=false} 且遇到重複指紋時拋出
     * @throws IllegalArgumentException         當批次清單為空、超量或條目格式不合法時拋出
     */
    @Override
    public EdmFingerprintImportedResult execute(ImportEdmFingerprintCommand command) {
        // 1. 驗證必要參數、正規化資料集名稱，並檢查批次筆數下限（非空）與上限（防單次交易過大）
        Objects.requireNonNull(command, "command must not be null");
        String datasetName = requireNonBlank(command.datasetName(), "datasetName").toUpperCase(Locale.ROOT);
        List<ImportEdmFingerprintItem> items = command.items();
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("items must not be empty");
        }
        if (items.size() > MAX_BATCH_IMPORT_SIZE) {
            throw new IllegalArgumentException("Batch import size exceeds maximum limit: " + MAX_BATCH_IMPORT_SIZE);
        }

        // 2. 初始化整批共用的建立時間與去重追蹤結構（seenInBatch 用於攔截同一請求內的重複指紋）
        Instant now = Instant.now();
        Set<String> seenInBatch = new HashSet<>();
        List<SaveEdmFingerprintCommand> toInsert = new ArrayList<>();
        int skippedDuplicates = 0;

        // 3. 逐筆解析指紋（嚴守零明文）並比對「批內重複」與「資料庫既有重複」
        for (ImportEdmFingerprintItem item : items) {
            Objects.requireNonNull(item, "batch item must not be null");
            ResolvedInput resolved = resolveFingerprintInput(
                item.fingerprintHash(),
                item.rawValue(),
                item.maskedHint()
            );
            String hash = resolved.fingerprintHash();
            boolean duplicated = !seenInBatch.add(hash) || repositoryPort.existsByFingerprintHash(hash);
            if (duplicated) {
                // 若要求嚴格不允許重複，立即拋出例外使整批 @Transactional 回滾（HTTP 409）
                if (!command.skipDuplicates()) {
                    throw new DuplicateEdmFingerprintException(hash);
                }
                skippedDuplicates++;
                continue;
            }
            // 組裝待落盤之自建指紋寫入命令（builtIn=false，僅含不可逆指紋與去敏資訊）
            toInsert.add(new SaveEdmFingerprintCommand(
                new EdmFingerprintId("edm-" + UUID.randomUUID()),
                hash,
                datasetName,
                normalizeOptional(item.externalRefId()),
                resolved.maskedHint(),
                normalizeDescription(item.description()),
                false,
                command.enabled(),
                now
            ));
        }

        // 4. 整批寫入資料庫，並僅於確有新增條目時觸發「單次」BloomFilter 無鎖原子熱重載
        if (!toInsert.isEmpty()) {
            repositoryPort.saveAll(toInsert);
        }
        List<EdmFingerprintGottenResult> active = repositoryPort.findAllEnabled();
        if (!toInsert.isEmpty()) {
            reloaderPort.reload(active);
        }

        // 5. 回傳批次統計結果（實際新增數、略過重複數與目前線上啟用指紋總數）
        return dtoAssembler.toImportedResult(
            datasetName,
            toInsert.size(),
            skippedDuplicates,
            active.size()
        );
    }

    /**
     * 更新既有 EDM 指紋之資料集分類、外部識別鍵、去敏提示、備註與啟停狀態並立即熱重載。
     *
     * @param command 更新指紋命令物件
     * @return 更新完成之指紋結果 DTO（不含明文）
     * @throws NullPointerException            當 {@code command} 或 {@code fingerprintId} 為 {@code null} 時拋出
     * @throws IllegalArgumentException        當 {@code datasetName} 為空或空白時拋出
     * @throws EdmFingerprintNotFoundException 當查無指定識別碼時拋出
     */
    @Override
    public EdmFingerprintUpdatedResult execute(UpdateEdmFingerprintCommand command) {
        // 1. 驗證必要識別碼並正規化資料集名稱（去空白並統一大寫）
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(command.fingerprintId(), "fingerprintId must not be null");
        String datasetName = requireNonBlank(command.datasetName(), "datasetName").toUpperCase(Locale.ROOT);

        // 2. 載入既有指紋條目（查無時拋出 404 對應例外），保留不可變之 fingerprintHash 與 builtIn 標記
        EdmFingerprintGottenResult existing = repositoryPort.findById(command.fingerprintId())
            .orElseThrow(() -> new EdmFingerprintNotFoundException(
                "EDM fingerprint not found: " + command.fingerprintId().value()));

        // 3. 組裝更新寫入命令、落盤並立即熱重載線上 BloomFilter 快照，再回傳更新完成 DTO
        SaveEdmFingerprintCommand toUpdate = new SaveEdmFingerprintCommand(
            existing.fingerprintId(),
            existing.fingerprintHash(),
            datasetName,
            normalizeOptional(command.externalRefId()),
            normalizeOptional(command.maskedHint()),
            normalizeDescription(command.description()),
            existing.builtIn(),
            command.enabled(),
            Instant.now()
        );
        repositoryPort.save(toUpdate);
        reloaderPort.reload(repositoryPort.findAllEnabled());
        return dtoAssembler.toUpdatedResult(toUpdate);
    }

    /**
     * 刪除自訂 EDM 指紋並立即熱重載；系統啟動預載種子條目不可硬刪除。
     *
     * @param command 刪除指紋命令物件
     * @throws NullPointerException            當 {@code command} 或 {@code fingerprintId} 為 {@code null} 時拋出
     * @throws EdmFingerprintNotFoundException 當查無指定識別碼時拋出
     * @throws IllegalArgumentException        當嘗試刪除系統預載種子條目時拋出
     */
    @Override
    public void execute(DeleteEdmFingerprintCommand command) {
        // 1. 驗證必要識別碼並載入目標條目（查無時拋出 404 對應例外）
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(command.fingerprintId(), "fingerprintId must not be null");

        EdmFingerprintGottenResult existing = repositoryPort.findById(command.fingerprintId())
            .orElseThrow(() -> new EdmFingerprintNotFoundException(
                "EDM fingerprint not found: " + command.fingerprintId().value()));

        // 2. 保護系統預載種子條目（builtIn=true 禁止硬刪除，應改以 PUT 停用）
        if (existing.builtIn()) {
            throw new IllegalArgumentException(
                "Built-in EDM fingerprint cannot be deleted; disable it via PUT instead: "
                    + existing.fingerprintId().value());
        }

        // 3. 刪除自訂指紋並立即熱重載線上 BloomFilter 快照
        repositoryPort.deleteById(existing.fingerprintId());
        reloaderPort.reload(repositoryPort.findAllEnabled());
    }

    /**
     * 解析單筆指紋輸入並落實零明文安全護欄（{@code fingerprintHash} 與 {@code rawValue} 嚴格二擇一）。
     * <p>
     * 若提供 {@code fingerprintHash} 則驗證並正規化為 64 碼小寫十六進位字串；
     * 若提供 {@code rawValue} 則須系統已開啟 {@code dlp.edm.allow-raw-import=true}，
     * 並於記憶體中即刻計算加鹽 SHA-256 指紋與不可逆去敏提示後隨即丟棄明文。
     *
     * @param fingerprintHash 呼叫端預先計算之 64 碼指紋（與 {@code rawValue} 互斥）
     * @param rawValue        選配原始值明文（僅於開啟 {@code allow-raw-import} 時允許）
     * @param requestedHint   呼叫端自訂之去敏提示（選填，為空時由系統自動產出）
     * @return 解析完成之 64 碼指紋與不可逆去敏提示
     * @throws IllegalArgumentException 當同時提供／皆未提供、未開放原值匯入或指紋格式不合法時拋出
     */
    private ResolvedInput resolveFingerprintInput(String fingerprintHash, String rawValue, String requestedHint) {
        boolean hasHash = fingerprintHash != null && !fingerprintHash.isBlank();
        boolean hasRaw = rawValue != null && !rawValue.isBlank();
        // 強制二擇一，避免呼叫端混傳造成語意模糊
        if (hasHash == hasRaw) {
            throw new IllegalArgumentException(
                "Provide exactly one of 'fingerprintHash' or 'rawValue'");
        }
        // 模式 A（正式環境推薦）：直接使用上游離線算妥之 64 碼預雜湊指紋
        if (hasHash) {
            String normalizedHash = hasherPort.normalizePrehashed(fingerprintHash);
            return new ResolvedInput(normalizedHash, normalizeOptional(requestedHint));
        }
        // 模式 B（受控測試／內網選配）：須明確開啟安全開關才允許即時雜湊
        if (!hasherPort.isRawImportAllowed()) {
            throw new IllegalArgumentException(
                "Raw value EDM import is disabled (dlp.edm.allow-raw-import=false); supply 64-hex 'fingerprintHash' instead");
        }
        // 於記憶體即刻單向加鹽雜湊並補齊不可逆去敏提示，絕不保留或回傳原文
        String computedHash = hasherPort.hashRawValue(rawValue);
        String hint = normalizeOptional(requestedHint);
        if (hint == null) {
            hint = hasherPort.generateMaskedHint(rawValue);
        }
        return new ResolvedInput(computedHash, hint);
    }

    /**
     * 檢核必要字串欄位不得為 {@code null} 或空白，並回傳去除前後空白之正規化字串。
     *
     * @param value     待檢核字串
     * @param fieldName 欄位名稱（供錯誤訊息定位用）
     * @return 去除前後空白之非空字串
     * @throws IllegalArgumentException 當字串為 {@code null} 或僅含空白時拋出
     */
    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
        return value.trim();
    }

    /**
     * 正規化選填字串欄位：若為 {@code null} 或僅含空白則轉為 {@code null}，否則去除前後空白。
     *
     * @param value 選填字串
     * @return 正規化後字串或 {@code null}
     */
    private static String normalizeOptional(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    /**
     * 正規化管理備註欄位：將 {@code null} 轉為空字串並去除前後空白。
     *
     * @param description 原始備註字串（可為 {@code null}）
     * @return 正規化後之非空備註字串
     */
    private static String normalizeDescription(String description) {
        return description == null ? "" : description.trim();
    }

    /**
     * 指紋輸入解析完成之內部不可變資料載體（僅含不可逆雜湊指紋與去敏提示，不含明文）。
     *
     * @param fingerprintHash 64 碼小寫 Salted SHA-256 指紋
     * @param maskedHint      不可逆去敏顯示提示（可為 {@code null}）
     */
    private record ResolvedInput(String fingerprintHash, String maskedHint) {
    }
}
