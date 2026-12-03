package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.AuditRecorderPort;
import com.dlp.application.shared.command.RecordAuditCommand;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.infrastructure.persistence.audit.entity.InspectionAuditEntity;
import com.dlp.infrastructure.persistence.audit.repository.InspectionAuditJpaRepository;
import com.dlp.infrastructure.persistence.finding.entity.InspectionFindingEntity;
import com.dlp.infrastructure.persistence.finding.repository.InspectionFindingJpaRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 去敏稽核紀錄輸出出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link AuditRecorderPort}，協調 {@link InspectionAuditJpaRepository} 與
 * {@link InspectionFindingJpaRepository}，以充血工廠方法寫入不可變的掃描稽核主表與
 * 已去敏命中明細，確保零明文落盤原則。
 */
@Component
public class AuditRecorderAdapter implements AuditRecorderPort {

    private static final String FALLBACK_REDACTED_SNIPPET = "[REDACTED]";

    private final InspectionAuditJpaRepository inspectionAuditJpaRepository;
    private final InspectionFindingJpaRepository inspectionFindingJpaRepository;

    /**
     * 建立去敏稽核紀錄出站適配器。
     *
     * @param inspectionAuditJpaRepository   掃描稽核主表 JPA 儲存庫
     * @param inspectionFindingJpaRepository 去敏命中明細 JPA 儲存庫
     */
    public AuditRecorderAdapter(
            InspectionAuditJpaRepository inspectionAuditJpaRepository,
            InspectionFindingJpaRepository inspectionFindingJpaRepository
    ) {
        this.inspectionAuditJpaRepository = Objects.requireNonNull(
                inspectionAuditJpaRepository, "inspectionAuditJpaRepository must not be null");
        this.inspectionFindingJpaRepository = Objects.requireNonNull(
                inspectionFindingJpaRepository, "inspectionFindingJpaRepository must not be null");
    }

    /**
     * 將掃描稽核摘要與所有已去敏命中明細持久化至資料庫。
     *
     * @param command 去敏稽核紀錄命令物件
     */
    @Override
    @Transactional
    public void record(RecordAuditCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Instant occurredAt = command.occurredAt() == null ? Instant.now() : command.occurredAt();
        List<DetectionFindingGottenResult> findings = command.findings() == null ? List.of() : command.findings();
        List<String> detectedTypeNames = command.detectedTypes() == null
                ? List.of()
                : command.detectedTypes().stream().map(Enum::name).toList();

        InspectionAuditEntity auditEntity = InspectionAuditEntity.record(
                command.inspectionId().value(),
                command.traceId(),
                command.policyId().value(),
                command.channel().name(),
                command.detectedMimeType(),
                command.action().name(),
                command.highestScore(),
                findings.size(),
                detectedTypeNames,
                occurredAt
        );
        inspectionAuditJpaRepository.saveAndFlush(auditEntity);

        if (!findings.isEmpty()) {
            List<InspectionFindingEntity> findingEntities = new ArrayList<>(findings.size());
            for (DetectionFindingGottenResult finding : findings) {
                String safeSnippet = (finding.maskedSnippet() == null || finding.maskedSnippet().isBlank())
                        ? FALLBACK_REDACTED_SNIPPET
                        : finding.maskedSnippet();
                findingEntities.add(InspectionFindingEntity.record(
                        "find-" + UUID.randomUUID(),
                        command.inspectionId().value(),
                        finding.sensitivityType().name(),
                        finding.span().startIndex(),
                        finding.span().endIndex(),
                        finding.score().value(),
                        finding.detectorName(),
                        safeSnippet,
                        occurredAt
                ));
            }
            inspectionFindingJpaRepository.saveAllAndFlush(findingEntities);
        }
    }
}
