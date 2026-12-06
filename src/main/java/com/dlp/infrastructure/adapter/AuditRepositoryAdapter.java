package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.AuditRepositoryPort;
import com.dlp.application.shared.dto.AuditFindingGottenResult;
import com.dlp.application.shared.dto.AuditGottenResult;
import com.dlp.application.shared.dto.AuditSearchedResult;
import com.dlp.application.shared.dto.AuditStatisticsGottenResult;
import com.dlp.application.shared.query.GetAuditStatisticsQuery;
import com.dlp.application.shared.query.ListAuditQuery;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.InspectionId;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.persistence.audit.entity.InspectionAuditEntity;
import com.dlp.infrastructure.persistence.audit.repository.InspectionAuditJpaRepository;
import com.dlp.infrastructure.persistence.finding.entity.InspectionFindingEntity;
import com.dlp.infrastructure.persistence.finding.repository.InspectionFindingJpaRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/**
 * 去敏稽核紀錄檢索與統計出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link AuditRepositoryPort}，透過 JPA {@link Specification} 執行跨資料庫可攜（H2 / PostgreSQL / MySQL）
 * 的複合條件查詢、分頁與多維度統計聚合，將 {@link InspectionAuditEntity} 與 {@link InspectionFindingEntity}
 * 轉換為純應用層 DTO。
 */
@Component
public class AuditRepositoryAdapter implements AuditRepositoryPort {

    private static final Sort DEFAULT_SORT = Sort.by(
            Sort.Order.desc("inspectedAt"),
            Sort.Order.desc("inspectionId")
    );

    private final InspectionAuditJpaRepository auditRepository;
    private final InspectionFindingJpaRepository findingRepository;

    /**
     * 建立去敏稽核查詢與統計適配器。
     *
     * @param auditRepository   掃描稽核主表 JPA 儲存庫
     * @param findingRepository 去敏命中明細 JPA 儲存庫
     */
    public AuditRepositoryAdapter(
            InspectionAuditJpaRepository auditRepository,
            InspectionFindingJpaRepository findingRepository
    ) {
        this.auditRepository = Objects.requireNonNull(auditRepository, "auditRepository must not be null");
        this.findingRepository = Objects.requireNonNull(findingRepository, "findingRepository must not be null");
    }

    /**
     * 依複合篩選條件分頁檢索去敏稽核主檔清單（依掃描時間由新至舊排序）。
     *
     * @param query 複合查詢與分頁條件物件
     * @return 分頁去敏稽核檢索結果 DTO
     */
    @Override
    public AuditSearchedResult search(ListAuditQuery query) {
        Objects.requireNonNull(query, "query must not be null");
        Specification<InspectionAuditEntity> spec = buildAuditSpecification(
                query.traceId(),
                query.policyId(),
                query.channel(),
                query.action(),
                query.from(),
                query.to()
        );

        // 當未指定 sensitivityType（儲存於 JSON 欄位）時，直接由資料庫執行原生分頁查詢
        if (query.sensitivityType() == null) {
            Page<InspectionAuditEntity> pageResult = auditRepository.findAll(
                    spec, PageRequest.of(query.page(), query.size(), DEFAULT_SORT));
            List<AuditGottenResult> items = pageResult.getContent().stream()
                    .map(entity -> toAuditResult(entity, List.of()))
                    .toList();
            return new AuditSearchedResult(
                    items,
                    pageResult.getTotalElements(),
                    query.page(),
                    query.size(),
                    pageResult.getTotalPages()
            );
        }

        // 當指定 sensitivityType 時，透過跨資料庫相容的充血查詢方法精準過濾並切片分頁
        String targetType = query.sensitivityType().name();
        List<InspectionAuditEntity> filtered = auditRepository.findAll(spec, DEFAULT_SORT).stream()
                .filter(entity -> entity.containsSensitivityType(targetType))
                .toList();
        return sliceFilteredPage(filtered, query.page(), query.size());
    }

    /**
     * 依掃描檢查識別碼查詢單筆去敏稽核主檔與其所有已去敏命中明細。
     *
     * @param inspectionId 單次掃描檢查唯一識別碼
     * @return 單筆去敏稽核完整 DTO
     */
    @Override
    public Optional<AuditGottenResult> findByIdWithFindings(InspectionId inspectionId) {
        Objects.requireNonNull(inspectionId, "inspectionId must not be null");
        return auditRepository.findById(inspectionId.value())
                .map(entity -> {
                    List<AuditFindingGottenResult> findings = findingRepository
                            .findByInspectionIdOrderByStartIndexAscConfidenceScoreDesc(entity.getInspectionId())
                            .stream()
                            .map(AuditRepositoryAdapter::toFindingResult)
                            .toList();
                    return toAuditResult(entity, findings);
                });
    }

    /**
     * 依選填策略、管道與時間區間彙整去敏稽核統計摘要。
     *
     * @param query 統計篩選條件物件
     * @return 去敏稽核統計摘要 DTO
     */
    @Override
    public AuditStatisticsGottenResult summarize(GetAuditStatisticsQuery query) {
        Objects.requireNonNull(query, "query must not be null");
        Specification<InspectionAuditEntity> spec = buildAuditSpecification(
                null,
                query.policyId(),
                query.channel(),
                null,
                query.from(),
                query.to()
        );
        List<InspectionAuditEntity> audits = auditRepository.findAll(spec);
        if (audits.isEmpty()) {
            return emptyStatistics();
        }

        Map<DispositionAction, Long> countByAction = new EnumMap<>(DispositionAction.class);
        Map<ContentChannel, Long> countByChannel = new EnumMap<>(ContentChannel.class);
        List<String> inspectionIds = new ArrayList<>(audits.size());

        for (InspectionAuditEntity audit : audits) {
            inspectionIds.add(audit.getInspectionId());
            DispositionAction action = DispositionAction.valueOf(audit.getDispositionAction());
            ContentChannel channel = ContentChannel.valueOf(audit.getChannel());
            countByAction.merge(action, 1L, Long::sum);
            countByChannel.merge(channel, 1L, Long::sum);
        }

        List<InspectionFindingEntity> findings = findingRepository.findByInspectionIdIn(inspectionIds);
        Map<SensitivityType, Long> countByType = new EnumMap<>(SensitivityType.class);
        Map<String, Long> countByDetector = new TreeMap<>();
        for (InspectionFindingEntity finding : findings) {
            SensitivityType type = SensitivityType.valueOf(finding.getSensitivityType());
            countByType.merge(type, 1L, Long::sum);
            countByDetector.merge(finding.getDetectorName(), 1L, Long::sum);
        }

        return new AuditStatisticsGottenResult(
                audits.size(),
                findings.size(),
                countByAction.getOrDefault(DispositionAction.BLOCK, 0L),
                countByAction.getOrDefault(DispositionAction.MASK, 0L),
                countByAction.getOrDefault(DispositionAction.AUDIT, 0L),
                countByAction.getOrDefault(DispositionAction.DELEGATE_ENCRYPT, 0L),
                Map.copyOf(countByAction),
                Map.copyOf(countByChannel),
                Map.copyOf(countByType),
                Map.copyOf(countByDetector)
        );
    }

    private static Specification<InspectionAuditEntity> buildAuditSpecification(
            String traceId,
            PolicyId policyId,
            ContentChannel channel,
            DispositionAction action,
            Instant from,
            Instant to
    ) {
        return (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (traceId != null && !traceId.isBlank()) {
                predicates.add(cb.equal(root.get("traceId"), traceId.trim()));
            }
            if (policyId != null) {
                predicates.add(cb.equal(root.get("policyId"), policyId.value()));
            }
            if (channel != null) {
                predicates.add(cb.equal(root.get("channel"), channel.name()));
            }
            if (action != null) {
                predicates.add(cb.equal(root.get("dispositionAction"), action.name()));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("inspectedAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("inspectedAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static AuditSearchedResult sliceFilteredPage(
            List<InspectionAuditEntity> filtered,
            int page,
            int size
    ) {
        long total = filtered.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        int fromIndex = Math.min(page * size, filtered.size());
        int toIndex = Math.min(fromIndex + size, filtered.size());
        List<AuditGottenResult> pageItems = filtered.subList(fromIndex, toIndex).stream()
                .map(entity -> toAuditResult(entity, List.of()))
                .toList();
        return new AuditSearchedResult(pageItems, total, page, size, totalPages);
    }

    private static AuditStatisticsGottenResult emptyStatistics() {
        return new AuditStatisticsGottenResult(
                0L, 0L, 0L, 0L, 0L, 0L,
                Map.of(), Map.of(), Map.of(), Map.of()
        );
    }

    private static AuditGottenResult toAuditResult(
            InspectionAuditEntity entity,
            List<AuditFindingGottenResult> findings
    ) {
        List<SensitivityType> types = entity.getDetectedTypes().stream()
                .map(SensitivityType::valueOf)
                .toList();
        return new AuditGottenResult(
                new InspectionId(entity.getInspectionId()),
                entity.getTraceId(),
                new PolicyId(entity.getPolicyId()),
                ContentChannel.valueOf(entity.getChannel()),
                entity.getDetectedMimeType(),
                DispositionAction.valueOf(entity.getDispositionAction()),
                entity.getHighestScore(),
                entity.getFindingCount(),
                types,
                entity.getInspectedAt(),
                findings
        );
    }

    private static AuditFindingGottenResult toFindingResult(InspectionFindingEntity entity) {
        return new AuditFindingGottenResult(
                entity.getFindingId(),
                SensitivityType.valueOf(entity.getSensitivityType()),
                entity.getStartIndex(),
                entity.getEndIndex(),
                entity.getConfidenceScore(),
                entity.getDetectorName(),
                entity.getMaskedSnippet(),
                entity.getCreatedAt()
        );
    }
}
