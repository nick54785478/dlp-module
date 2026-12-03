package com.dlp.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.infrastructure.persistence.audit.entity.InspectionAuditEntity;
import com.dlp.infrastructure.persistence.audit.repository.InspectionAuditJpaRepository;
import com.dlp.infrastructure.persistence.finding.entity.InspectionFindingEntity;
import com.dlp.infrastructure.persistence.finding.repository.InspectionFindingJpaRepository;
import com.dlp.infrastructure.persistence.policy.entity.PolicyEntity;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import com.dlp.infrastructure.persistence.rule.entity.PolicyRuleEntity;
import com.dlp.infrastructure.persistence.rule.repository.PolicyRuleJpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * DLP 基礎設施層 JPA 持久化與充血模型整合測試（H2 嵌入式資料庫）。
 * <p>
 * 驗證 {@link PolicyEntity}、{@link PolicyRuleEntity}、
 * {@link InspectionAuditEntity} 與 {@link InspectionFindingEntity}
 * 於 H2 環境下的建表、JSON 清單欄位轉換、充血行為方法與不變條件檢核皆運作正常。
 */
@SpringBootTest
@Transactional
class DlpPersistenceJpaTests {

    @Autowired
    private PolicyJpaRepository policyJpaRepository;

    @Autowired
    private PolicyRuleJpaRepository policyRuleJpaRepository;

    @Autowired
    private InspectionAuditJpaRepository inspectionAuditJpaRepository;

    @Autowired
    private InspectionFindingJpaRepository inspectionFindingJpaRepository;

    /**
     * Feature: DLP 防護策略與規則明細充血模型持久化
     * Scenario: 透過充血工廠方法建立策略與規則並驗證異動行為及 H2 持久化
     *   Given 以 PolicyEntity.create 與 PolicyRuleEntity.create 建立啟用中之策略與台灣身分證規則
     *   When 執行策略啟用新分類、三段處置判定、規則計分與寫入 H2 資料庫
     *   Then 資料庫能完整保存與還原設定，且所有充血行為計算結果符合業務預期
     */
    @Test
    void shouldPersistAndExecuteRichBehaviorsForPolicyAndRuleInH2() {
        Instant createdAt = Instant.parse("2026-12-03T00:00:00Z");
        Instant updatedAt = Instant.parse("2026-12-03T00:10:00Z");

        PolicyEntity policy = PolicyEntity.create(
                "policy-test-001",
                "test-tw-dlp",
                "台灣個資測試防護策略",
                true,
                false,
                List.of("TW_NATIONAL_ID", "TW_UNIFIED_BUSINESS_NO", "TW_NATIONAL_ID"),
                0.4,
                0.7,
                0.9,
                "MASK",
                "PARTIAL_MASK",
                createdAt
        );
        policy.enableSensitivityType("CREDIT_CARD", updatedAt);

        PolicyRuleEntity rule = PolicyRuleEntity.create(
                "rule-tw-id",
                "policy-test-001",
                "TW_NATIONAL_ID",
                true,
                0.4,
                0.4,
                List.of("身分證", "身分證字號"),
                0.2,
                createdAt
        );
        rule.addContextKeyword("ID", updatedAt);

        assertThat(policy.decideDisposition(0.2)).isEqualTo("ALLOW");
        assertThat(policy.decideDisposition(0.5)).isEqualTo("AUDIT");
        assertThat(policy.decideDisposition(0.75)).isEqualTo("MASK");
        assertThat(policy.decideDisposition(0.95)).isEqualTo("BLOCK");
        assertThat(rule.calculateScore(false, false)).isEqualTo(0.4);
        assertThat(rule.calculateScore(true, false)).isEqualTo(0.8);
        assertThat(rule.calculateScore(true, true)).isEqualTo(1.0);

        policyJpaRepository.saveAndFlush(policy);
        policyRuleJpaRepository.saveAndFlush(rule);

        Optional<PolicyEntity> reloadedPolicy = policyJpaRepository.findById("policy-test-001");
        assertThat(reloadedPolicy).isPresent();
        assertThat(reloadedPolicy.get().getEnabledSensitivityTypes())
                .containsExactly("TW_NATIONAL_ID", "TW_UNIFIED_BUSINESS_NO", "CREDIT_CARD");
        assertThat(reloadedPolicy.get().supportsSensitivityType("CREDIT_CARD")).isTrue();
        assertThat(policyJpaRepository.existsByName("test-tw-dlp")).isTrue();

        List<PolicyRuleEntity> rules = policyRuleJpaRepository.findByPolicyId("policy-test-001");
        assertThat(rules).hasSize(1);
        assertThat(rules.get(0).getContextKeywords()).containsExactly("身分證", "身分證字號", "ID");
    }

    /**
     * Feature: DLP 掃描去敏稽核紀錄充血模型持久化
     * Scenario: 透過不可變工廠方法記錄掃描稽核主表與命中明細並驗證查詢語意行為
     *   Given 一筆命中台灣身分證字號並執行遮罩的掃描稽核主表與去敏明細紀錄
     *   When 透過 InspectionAuditJpaRepository 與 InspectionFindingJpaRepository 寫入 H2 資料庫
     *   Then 可依 traceId 與 inspectionId 查回完整風險摘要、已遮罩證據片段與正確的領域查詢行為結果
     */
    @Test
    void shouldPersistAndExecuteRichBehaviorsForAuditAndFindingInH2() {
        Instant now = Instant.parse("2026-12-03T00:05:00Z");
        InspectionAuditEntity audit = InspectionAuditEntity.record(
                "insp-001",
                "trace-abc-123",
                "policy-default",
                "API_PAYLOAD",
                "text/plain",
                "MASK",
                0.95,
                1,
                List.of("TW_NATIONAL_ID", "TW_NATIONAL_ID"),
                now
        );
        InspectionFindingEntity finding = InspectionFindingEntity.record(
                "find-001",
                "insp-001",
                "TW_NATIONAL_ID",
                4,
                14,
                0.95,
                "pattern-re2j",
                "身分證：A12****789",
                now
        );

        inspectionAuditJpaRepository.saveAndFlush(audit);
        inspectionFindingJpaRepository.saveAndFlush(finding);

        List<InspectionAuditEntity> audits = inspectionAuditJpaRepository.findByTraceId("trace-abc-123");
        assertThat(audits).hasSize(1);
        InspectionAuditEntity savedAudit = audits.get(0);
        assertThat(savedAudit.getDetectedTypes()).containsExactly("TW_NATIONAL_ID");
        assertThat(savedAudit.requiresAuditAttention()).isTrue();
        assertThat(savedAudit.isBlocked()).isFalse();
        assertThat(savedAudit.hasSensitiveFindings()).isTrue();
        assertThat(savedAudit.containsSensitivityType("TW_NATIONAL_ID")).isTrue();

        List<InspectionFindingEntity> findings = inspectionFindingJpaRepository.findByInspectionId("insp-001");
        assertThat(findings).hasSize(1);
        InspectionFindingEntity savedFinding = findings.get(0);
        assertThat(savedFinding.getMaskedSnippet()).isEqualTo("身分證：A12****789");
        assertThat(savedFinding.spanLength()).isEqualTo(10);
        assertThat(savedFinding.meetsThreshold(0.9)).isTrue();
    }

    /**
     * Feature: 充血模型不變條件與封裝性保護
     * Scenario: 當傳入非法門檻順序、停用策略設為預設、非法區間或空白遮罩片段時應拒絕執行
     *   Given 各種違反領域不變條件的輸入參數與狀態轉換
     *   When 呼叫各實體工廠方法或狀態異動行為方法
     *   Then 系統必須拋出對應例外並拒絕外部直接修改唯讀集合
     */
    @Test
    void shouldEnforceRichModelInvariantsAndEncapsulation() {
        Instant now = Instant.parse("2026-12-03T00:20:00Z");

        assertThatThrownBy(() -> PolicyEntity.create(
                "p-invalid", "bad-thresholds", "", true, false,
                List.of("EMAIL"), 0.8, 0.5, 0.9, "MASK", "FULL_REDACT", now
        )).isInstanceOf(IllegalArgumentException.class);

        PolicyEntity policy = PolicyEntity.create(
                "p-valid", "valid-policy", "", true, true,
                List.of("EMAIL"), 0.4, 0.7, 0.9, "MASK", "FULL_REDACT", now
        );
        policy.disable(now);
        assertThat(policy.isDefaultPolicy()).isFalse();
        assertThatThrownBy(() -> policy.markAsDefault(now))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> policy.getEnabledSensitivityTypes().add("API_KEY"))
                .isInstanceOf(UnsupportedOperationException.class);

        assertThatThrownBy(() -> InspectionFindingEntity.record(
                "f-invalid", "insp-001", "EMAIL", 10, 5, 0.8, "pattern-re2j", "***", now
        )).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> InspectionFindingEntity.record(
                "f-blank-snippet", "insp-001", "EMAIL", 0, 5, 0.8, "pattern-re2j", "   ", now
        )).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> InspectionAuditEntity.record(
                "a-inconsistent", null, "p-valid", "TEXT", "text/plain",
                "ALLOW", 0.0, 0, List.of("EMAIL"), now
        )).isInstanceOf(IllegalArgumentException.class);
    }
}
