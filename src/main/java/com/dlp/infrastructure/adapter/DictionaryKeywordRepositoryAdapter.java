package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.DictionaryKeywordRepositoryPort;
import com.dlp.application.shared.dto.DictionaryKeywordGottenResult;
import com.dlp.application.shared.dto.DictionaryKeywordSearchedResult;
import com.dlp.application.shared.query.ListDictionaryKeywordQuery;
import com.dlp.application.shared.vo.DictionaryKeywordId;
import com.dlp.infrastructure.persistence.dictionary.entity.DictionaryKeywordEntity;
import com.dlp.infrastructure.persistence.dictionary.repository.DictionaryKeywordJpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 敏感詞典持久化出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link DictionaryKeywordRepositoryPort}，協調 {@link DictionaryKeywordJpaRepository} 與
 * 充血實體 {@link DictionaryKeywordEntity}，於基礎設施邊界隔離 ORM 技術細節。
 */
@Component
public class DictionaryKeywordRepositoryAdapter implements DictionaryKeywordRepositoryPort {

    private final DictionaryKeywordJpaRepository repository;

    /**
     * 建立敏感詞典持久化適配器。
     *
     * @param repository 敏感詞典 Spring Data JPA 儲存庫
     */
    public DictionaryKeywordRepositoryAdapter(DictionaryKeywordJpaRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
    }

    @Override
    public DictionaryKeywordGottenResult save(DictionaryKeywordGottenResult keyword) {
        Objects.requireNonNull(keyword, "keyword must not be null");
        Instant timestamp = keyword.updatedAt() == null ? Instant.now() : keyword.updatedAt();
        DictionaryKeywordEntity entity = repository.findById(keyword.keywordId().value())
                .map(existing -> {
                    existing.updateDefinition(
                            keyword.category(),
                            keyword.confidenceScore(),
                            keyword.description(),
                            keyword.enabled(),
                            timestamp
                    );
                    return existing;
                })
                .orElseGet(() -> DictionaryKeywordEntity.create(
                        keyword.keywordId().value(),
                        keyword.keyword(),
                        keyword.category(),
                        keyword.confidenceScore(),
                        keyword.description(),
                        keyword.builtIn(),
                        keyword.enabled(),
                        timestamp
                ));
        DictionaryKeywordEntity saved = repository.saveAndFlush(entity);
        return toResult(saved);
    }

    @Override
    public Optional<DictionaryKeywordGottenResult> findById(DictionaryKeywordId keywordId) {
        Objects.requireNonNull(keywordId, "keywordId must not be null");
        return repository.findById(keywordId.value()).map(this::toResult);
    }

    @Override
    public boolean existsByNormalizedKeyword(String normalizedKeyword) {
        if (normalizedKeyword == null || normalizedKeyword.isBlank()) {
            return false;
        }
        return repository.existsByNormalizedKeyword(normalizedKeyword.trim().toLowerCase(Locale.ROOT));
    }

    @Override
    public DictionaryKeywordSearchedResult search(ListDictionaryKeywordQuery query) {
        List<DictionaryKeywordEntity> all = repository.findAllByOrderByBuiltInDescNormalizedKeywordAsc();
        boolean enabledOnly = query != null && query.enabledOnly();
        String categoryFilter = normalizeFilter(query == null ? null : query.category());
        String keywordFilter = normalizeFilter(query == null ? null : query.keyword());

        List<DictionaryKeywordGottenResult> matched = all.stream()
                .filter(e -> !enabledOnly || e.isEnabled())
                .filter(e -> categoryFilter == null || e.getCategory().equalsIgnoreCase(categoryFilter))
                .filter(e -> matchesKeyword(e, keywordFilter))
                .map(this::toResult)
                .toList();
        return new DictionaryKeywordSearchedResult(matched, matched.size());
    }

    @Override
    public List<DictionaryKeywordGottenResult> findAllEnabled() {
        return repository.findByEnabledTrueOrderByNormalizedKeywordAsc().stream()
                .map(this::toResult)
                .toList();
    }

    @Override
    public void deleteById(DictionaryKeywordId keywordId) {
        Objects.requireNonNull(keywordId, "keywordId must not be null");
        repository.deleteById(keywordId.value());
        repository.flush();
    }

    private static boolean matchesKeyword(DictionaryKeywordEntity entity, String keywordFilter) {
        if (keywordFilter == null) {
            return true;
        }
        String lower = keywordFilter.toLowerCase(Locale.ROOT);
        return entity.getNormalizedKeyword().contains(lower)
                || entity.getCategory().toLowerCase(Locale.ROOT).contains(lower)
                || entity.getDescription().toLowerCase(Locale.ROOT).contains(lower);
    }

    private static String normalizeFilter(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private DictionaryKeywordGottenResult toResult(DictionaryKeywordEntity entity) {
        return new DictionaryKeywordGottenResult(
                new DictionaryKeywordId(entity.getKeywordId()),
                entity.getKeyword(),
                entity.getNormalizedKeyword(),
                entity.getCategory(),
                entity.getConfidenceScore(),
                entity.getDescription(),
                entity.isBuiltIn(),
                entity.isEnabled(),
                entity.getUpdatedAt()
        );
    }
}
