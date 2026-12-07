package com.dlp.application.service;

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
import com.dlp.application.shared.command.UpdateEdmFingerprintCommand;
import com.dlp.application.shared.dto.EdmFingerprintBatchGottenResult;
import com.dlp.application.shared.dto.EdmFingerprintGottenResult;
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

    /**
     * 建立 EDM 指紋庫寫入端服務。
     *
     * @param repositoryPort EDM 指紋持久化出站埠
     * @param reloaderPort   EDM 線上快照無鎖熱重載出站埠
     * @param hasherPort     EDM 指紋驗證與加鹽雜湊出站埠
     */
    public EdmFingerprintCommandService(
            EdmFingerprintRepositoryPort repositoryPort,
            EdmFingerprintReloaderPort reloaderPort,
            EdmFingerprintHasherPort hasherPort
    ) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
        this.reloaderPort = Objects.requireNonNull(reloaderPort, "reloaderPort must not be null");
        this.hasherPort = Objects.requireNonNull(hasherPort, "hasherPort must not be null");
    }

    /**
     * 新增單筆 EDM 指紋並立即觸發 {@code BloomFilter} 無鎖熱重載。
     *
     * @param command 新增指紋命令物件
     * @return 建立完成之指紋 DTO（不含明文）
     * @throws DuplicateEdmFingerprintException 當相同指紋已存在時拋出
     * @throws IllegalArgumentException         當未提供有效指紋／原值、未開放原值匯入或格式非法時拋出
     */
    @Override
    public EdmFingerprintGottenResult execute(CreateEdmFingerprintCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        String datasetName = requireNonBlank(command.datasetName(), "datasetName").toUpperCase(Locale.ROOT);
        ResolvedInput resolved = resolveFingerprintInput(
                command.fingerprintHash(),
                command.rawValue(),
                command.maskedHint()
        );
        if (repositoryPort.existsByFingerprintHash(resolved.fingerprintHash())) {
            throw new DuplicateEdmFingerprintException(resolved.fingerprintHash());
        }

        EdmFingerprintGottenResult toSave = new EdmFingerprintGottenResult(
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
        EdmFingerprintGottenResult saved = repositoryPort.save(toSave);
        reloaderPort.reload(repositoryPort.findAllEnabled());
        return saved;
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
    public EdmFingerprintBatchGottenResult execute(ImportEdmFingerprintCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        String datasetName = requireNonBlank(command.datasetName(), "datasetName").toUpperCase(Locale.ROOT);
        List<ImportEdmFingerprintItem> items = command.items();
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("items must not be empty");
        }
        if (items.size() > MAX_BATCH_IMPORT_SIZE) {
            throw new IllegalArgumentException("Batch import size exceeds maximum limit: " + MAX_BATCH_IMPORT_SIZE);
        }

        Instant now = Instant.now();
        Set<String> seenInBatch = new HashSet<>();
        List<EdmFingerprintGottenResult> toInsert = new ArrayList<>();
        int skippedDuplicates = 0;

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
                if (!command.skipDuplicates()) {
                    throw new DuplicateEdmFingerprintException(hash);
                }
                skippedDuplicates++;
                continue;
            }
            toInsert.add(new EdmFingerprintGottenResult(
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

        if (!toInsert.isEmpty()) {
            repositoryPort.saveAll(toInsert);
        }
        List<EdmFingerprintGottenResult> active = repositoryPort.findAllEnabled();
        if (!toInsert.isEmpty()) {
            reloaderPort.reload(active);
        }
        return new EdmFingerprintBatchGottenResult(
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
     * @return 更新完成之指紋 DTO
     * @throws EdmFingerprintNotFoundException 當查無指定識別碼時拋出
     */
    @Override
    public EdmFingerprintGottenResult execute(UpdateEdmFingerprintCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(command.fingerprintId(), "fingerprintId must not be null");
        String datasetName = requireNonBlank(command.datasetName(), "datasetName").toUpperCase(Locale.ROOT);

        EdmFingerprintGottenResult existing = repositoryPort.findById(command.fingerprintId())
                .orElseThrow(() -> new EdmFingerprintNotFoundException(
                        "EDM fingerprint not found: " + command.fingerprintId().value()));

        EdmFingerprintGottenResult toUpdate = new EdmFingerprintGottenResult(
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
        EdmFingerprintGottenResult updated = repositoryPort.save(toUpdate);
        reloaderPort.reload(repositoryPort.findAllEnabled());
        return updated;
    }

    /**
     * 刪除自訂 EDM 指紋並立即熱重載；系統啟動預載種子條目不可硬刪除。
     *
     * @param command 刪除指紋命令物件
     * @throws EdmFingerprintNotFoundException 當查無指定識別碼時拋出
     * @throws IllegalArgumentException        當嘗試刪除系統預載種子條目時拋出
     */
    @Override
    public void execute(DeleteEdmFingerprintCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(command.fingerprintId(), "fingerprintId must not be null");

        EdmFingerprintGottenResult existing = repositoryPort.findById(command.fingerprintId())
                .orElseThrow(() -> new EdmFingerprintNotFoundException(
                        "EDM fingerprint not found: " + command.fingerprintId().value()));

        if (existing.builtIn()) {
            throw new IllegalArgumentException(
                    "Built-in EDM fingerprint cannot be deleted; disable it via PUT instead: "
                            + existing.fingerprintId().value());
        }

        repositoryPort.deleteById(existing.fingerprintId());
        reloaderPort.reload(repositoryPort.findAllEnabled());
    }

    private ResolvedInput resolveFingerprintInput(String fingerprintHash, String rawValue, String requestedHint) {
        boolean hasHash = fingerprintHash != null && !fingerprintHash.isBlank();
        boolean hasRaw = rawValue != null && !rawValue.isBlank();
        if (hasHash == hasRaw) {
            throw new IllegalArgumentException(
                    "Provide exactly one of 'fingerprintHash' or 'rawValue'");
        }
        if (hasHash) {
            String normalizedHash = hasherPort.normalizePrehashed(fingerprintHash);
            return new ResolvedInput(normalizedHash, normalizeOptional(requestedHint));
        }
        if (!hasherPort.isRawImportAllowed()) {
            throw new IllegalArgumentException(
                    "Raw value EDM import is disabled (dlp.edm.allow-raw-import=false); supply 64-hex 'fingerprintHash' instead");
        }
        String computedHash = hasherPort.hashRawValue(rawValue);
        String hint = normalizeOptional(requestedHint);
        if (hint == null) {
            hint = hasherPort.generateMaskedHint(rawValue);
        }
        return new ResolvedInput(computedHash, hint);
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
        return value.trim();
    }

    private static String normalizeOptional(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private static String normalizeDescription(String description) {
        return description == null ? "" : description.trim();
    }

    private record ResolvedInput(String fingerprintHash, String maskedHint) {
    }
}
