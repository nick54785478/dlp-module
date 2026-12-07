package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.EdmFingerprintRepositoryPort;
import com.dlp.application.shared.dto.EdmFingerprintGottenResult;
import com.dlp.application.shared.dto.EdmFingerprintSearchedResult;
import com.dlp.application.shared.query.ListEdmFingerprintQuery;
import com.dlp.application.shared.vo.EdmFingerprintId;
import com.dlp.infrastructure.persistence.edm.entity.EdmFingerprintEntity;
import com.dlp.infrastructure.persistence.edm.repository.EdmFingerprintJpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 企業精準名單（EDM）指紋庫持久化出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link EdmFingerprintRepositoryPort}，協調 {@link EdmFingerprintJpaRepository} 與
 * 充血實體 {@link EdmFingerprintEntity}，於基礎設施層邊界隔離 ORM 技術細節。
 */
@Component
public class EdmFingerprintRepositoryAdapter implements EdmFingerprintRepositoryPort {

    private final EdmFingerprintJpaRepository repository;

    /**
     * 建立 EDM 指紋持久化適配器。
     *
     * @param repository EDM 指紋 Spring Data JPA 儲存庫
     */
    public EdmFingerprintRepositoryAdapter(EdmFingerprintJpaRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
    }

    @Override
    public EdmFingerprintGottenResult save(EdmFingerprintGottenResult fingerprint) {
        Objects.requireNonNull(fingerprint, "fingerprint must not be null");
        Instant timestamp = fingerprint.updatedAt() == null ? Instant.now() : fingerprint.updatedAt();
        EdmFingerprintEntity entity = repository.findById(fingerprint.fingerprintId().value())
                .map(existing -> {
                    existing.updateMetadata(
                            fingerprint.datasetName(),
                            fingerprint.externalRefId(),
                            fingerprint.maskedHint(),
                            fingerprint.description(),
                            fingerprint.enabled(),
                            timestamp
                    );
                    return existing;
                })
                .orElseGet(() -> toNewEntity(fingerprint, timestamp));
        EdmFingerprintEntity saved = repository.saveAndFlush(entity);
        return toResult(saved);
    }

    @Override
    public List<EdmFingerprintGottenResult> saveAll(List<EdmFingerprintGottenResult> fingerprints) {
        if (fingerprints == null || fingerprints.isEmpty()) {
            return List.of();
        }
        Instant now = Instant.now();
        List<EdmFingerprintEntity> entities = fingerprints.stream()
                .filter(Objects::nonNull)
                .map(item -> toNewEntity(item, item.updatedAt() == null ? now : item.updatedAt()))
                .toList();
        List<EdmFingerprintEntity> saved = repository.saveAllAndFlush(entities);
        return saved.stream().map(this::toResult).toList();
    }

    @Override
    public Optional<EdmFingerprintGottenResult> findById(EdmFingerprintId fingerprintId) {
        Objects.requireNonNull(fingerprintId, "fingerprintId must not be null");
        return repository.findById(fingerprintId.value()).map(this::toResult);
    }

    @Override
    public boolean existsByFingerprintHash(String fingerprintHash) {
        if (fingerprintHash == null || fingerprintHash.isBlank()) {
            return false;
        }
        return repository.existsByFingerprintHash(fingerprintHash.trim().toLowerCase(Locale.ROOT));
    }

    @Override
    public EdmFingerprintSearchedResult search(ListEdmFingerprintQuery query) {
        List<EdmFingerprintEntity> all = repository.findAllByOrderByBuiltInDescDatasetNameAscFingerprintIdAsc();
        boolean enabledOnly = query != null && query.enabledOnly();
        String datasetFilter = normalizeFilter(query == null ? null : query.datasetName());
        String keywordFilter = normalizeFilter(query == null ? null : query.keyword());
        int page = query == null ? 0 : Math.max(0, query.page());
        int size = (query == null || query.size() <= 0) ? 20 : query.size();

        List<EdmFingerprintGottenResult> filtered = all.stream()
                .filter(e -> !enabledOnly || e.isEnabled())
                .filter(e -> datasetFilter == null || e.getDatasetName().equalsIgnoreCase(datasetFilter))
                .filter(e -> matchesKeyword(e, keywordFilter))
                .map(this::toResult)
                .toList();

        long totalCount = filtered.size();
        int totalPages = totalCount == 0 ? 0 : (int) ((totalCount + size - 1) / size);
        int fromIndex = Math.min(page * size, filtered.size());
        int toIndex = Math.min(fromIndex + size, filtered.size());
        List<EdmFingerprintGottenResult> pageItems = filtered.subList(fromIndex, toIndex);
        return new EdmFingerprintSearchedResult(pageItems, totalCount, page, size, totalPages);
    }

    @Override
    public List<EdmFingerprintGottenResult> findAllEnabled() {
        return repository.findByEnabledTrueOrderByDatasetNameAscFingerprintIdAsc().stream()
                .map(this::toResult)
                .toList();
    }

    @Override
    public void deleteById(EdmFingerprintId fingerprintId) {
        Objects.requireNonNull(fingerprintId, "fingerprintId must not be null");
        repository.deleteById(fingerprintId.value());
        repository.flush();
    }

    private static EdmFingerprintEntity toNewEntity(EdmFingerprintGottenResult item, Instant timestamp) {
        return EdmFingerprintEntity.create(
                item.fingerprintId().value(),
                item.fingerprintHash(),
                item.datasetName(),
                item.externalRefId(),
                item.maskedHint(),
                item.description(),
                item.builtIn(),
                item.enabled(),
                timestamp
        );
    }

    private static boolean matchesKeyword(EdmFingerprintEntity entity, String keywordFilter) {
        if (keywordFilter == null) {
            return true;
        }
        String lower = keywordFilter.toLowerCase(Locale.ROOT);
        return entity.getFingerprintHash().contains(lower)
                || entity.getDatasetName().toLowerCase(Locale.ROOT).contains(lower)
                || entity.getDescription().toLowerCase(Locale.ROOT).contains(lower)
                || containsIgnoreCase(entity.getExternalRefId(), lower)
                || containsIgnoreCase(entity.getMaskedHint(), lower);
    }

    private static boolean containsIgnoreCase(String field, String lowerNeedle) {
        return field != null && field.toLowerCase(Locale.ROOT).contains(lowerNeedle);
    }

    private static String normalizeFilter(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private EdmFingerprintGottenResult toResult(EdmFingerprintEntity entity) {
        return new EdmFingerprintGottenResult(
                new EdmFingerprintId(entity.getFingerprintId()),
                entity.getFingerprintHash(),
                entity.getDatasetName(),
                entity.getExternalRefId(),
                entity.getMaskedHint(),
                entity.getDescription(),
                entity.isBuiltIn(),
                entity.isEnabled(),
                entity.getUpdatedAt()
        );
    }
}
