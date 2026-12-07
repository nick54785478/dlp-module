package com.dlp.config.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.dlp.application.port.in.CreatePolicyUseCase;
import com.dlp.application.port.in.InspectTextUseCase;
import com.dlp.application.shared.command.CreatePolicyCommand;
import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.dto.InspectionGottenResult;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.edm.BloomFilterEdmEngine;
import com.dlp.infrastructure.persistence.policy.repository.PolicyJpaRepository;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * {@link DlpEdmProperties} 與 {@code application.yml} 零明文預先雜湊指紋綁定整合測試。
 * <p>
 * 驗證移除 {@code seed-values} 後，{@code application.yml} 維持零明文組態，
 * 僅透過預設 1 筆 {@code prehashed-fingerprints}（{@code VIP-PREHASH-0001}）完成開箱初始化，
 * 且預設 {@code allow-raw-import=false} 嚴守零明文匯入護欄。
 */
@SpringBootTest
class DlpEdmPropertiesBindingTests {

    @Autowired
    private DlpEdmProperties dlpEdmProperties;

    @Autowired
    private BloomFilterEdmEngine bloomFilterEdmEngine;

    @Autowired
    private CreatePolicyUseCase createPolicyUseCase;

    @Autowired
    private InspectTextUseCase inspectTextUseCase;

    @Autowired
    private PolicyJpaRepository policyJpaRepository;

    private String createdPolicyId;

    @AfterEach
    void tearDown() {
        if (createdPolicyId != null) {
            policyJpaRepository.deleteById(createdPolicyId);
            createdPolicyId = null;
        }
    }

    /**
     * Feature: application.yml 零明文 EDM 預先雜湊指紋綁定與預設安全開關驗證
     * Scenario: 移除 seed-values 後開箱啟動應僅載入 1 筆預先雜湊指紋且 allow-raw-import 預設為 false
     *   Given application.yml 僅配置 1 筆預先雜湊指紋（VIP-PREHASH-0001）且 allow-raw-import=false
     *   When 建立啟用 EXACT_DATA_MATCH 的策略，分別掃描 VIP-PREHASH-0001 與未匯入之客編 VIP-2026-88991
     *   Then 引擎索引總數應為 1、VIP-PREHASH-0001 即刻 BLOCK(0.95)、未經 API 匯入之 VIP-2026-88991 應 ALLOW
     */
    @Test
    void shouldLoadOnlyPrehashedZeroPlaintextFingerprintFromApplicationYmlByDefault() {
        assertThat(dlpEdmProperties.isAllowRawImport()).isFalse();
        assertThat(bloomFilterEdmEngine.indexedRecordCount()).isEqualTo(1);

        PolicyGottenResult edmPolicy = createPolicyUseCase.execute(new CreatePolicyCommand(
                "edm-default-binding-policy",
                "EDM 零明文預先雜湊綁定驗證策略",
                true,
                Set.of(SensitivityType.EXACT_DATA_MATCH),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ));
        createdPolicyId = edmPolicy.policyId().value();

        InspectionGottenResult prehashedResult = inspectTextUseCase.execute(new InspectTextCommand(
                edmPolicy.policyId(),
                ContentChannel.API_PAYLOAD,
                "零明文預先雜湊測試編碼：VIP-PREHASH-0001",
                false,
                "edm-default-prehashed-01"
        ));
        assertThat(prehashedResult.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(prehashedResult.highestScore()).isEqualTo(0.95);
        assertThat(prehashedResult.processedContent()).isNull();
        assertThat(prehashedResult.findings()).hasSize(1);
        assertThat(prehashedResult.findings().get(0).detectorName()).isEqualTo("edm-bloom-filter");

        // 未經 API 動態匯入 DB 的測試客編不應存在於預設組態中
        InspectionGottenResult unimportedResult = inspectTextUseCase.execute(new InspectTextCommand(
                edmPolicy.policyId(),
                ContentChannel.API_PAYLOAD,
                "尚未透過 API 匯入之客編 VIP-2026-88991",
                false,
                "edm-default-unimported-02"
        ));
        assertThat(unimportedResult.action()).isEqualTo(DispositionAction.ALLOW);
    }
}
