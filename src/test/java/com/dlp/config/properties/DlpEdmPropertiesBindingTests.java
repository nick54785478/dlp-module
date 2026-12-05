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
 * {@link DlpEdmProperties} 與 {@code application.yml} 預設測試資料綁定整合測試。
 * <p>
 * 驗證在不額外設定環境變數的開箱狀態下，{@code application.yml} 內建之預設 {@code prehashed-fingerprints}
 * 與 {@code seed-values} 能正確解析為 5 筆獨立指紋並即時攔截 VIP 客編、高管信箱與預先雜湊測試編碼。
 */
@SpringBootTest
class DlpEdmPropertiesBindingTests {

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
     * Feature: application.yml 開箱預設 EDM 測試資料自動載入與攔截驗證
     * Scenario: 不覆寫環境變數直接啟動應用時，應自動載入 1 筆預先雜湊指紋與 4 筆測試條目並於啟用 EDM 策略下即時阻斷
     *   Given application.yml 內建預設 prehashed-fingerprints（VIP-PREHASH-0001）與 4 筆 seed-values
     *   When 建立啟用 TW_NATIONAL_ID 與 EXACT_DATA_MATCH 的策略，分別掃描劇本三文本與 VIP-PREHASH-0001
     *   Then 引擎索引總數應為 5、兩次掃描結果皆為 BLOCK(0.95)、processedContent 為 null 且全數由 edm-bloom-filter 命中
     */
    @Test
    void shouldLoadDefaultTestDataFromApplicationYmlAndBlockVipAndPrehashedCodes() {
        assertThat(bloomFilterEdmEngine.indexedRecordCount()).isEqualTo(5);

        PolicyGottenResult edmPolicy = createPolicyUseCase.execute(new CreatePolicyCommand(
                "edm-default-binding-policy",
                "EDM 預設測試資料綁定驗證策略",
                true,
                Set.of(SensitivityType.TW_NATIONAL_ID, SensitivityType.EXACT_DATA_MATCH),
                new RiskThreshold(0.4, 0.7, 0.9),
                DispositionAction.MASK,
                MaskingMode.PARTIAL_MASK
        ));
        createdPolicyId = edmPolicy.policyId().value();

        InspectionGottenResult seedResult = inspectTextUseCase.execute(new InspectTextCommand(
                edmPolicy.policyId(),
                ContentChannel.API_PAYLOAD,
                "即將匯出客編VIP-2026-88991與高管信箱vip.ceo@corp.tw.",
                false,
                "edm-default-seed-03"
        ));
        assertThat(seedResult.action()).isEqualTo(DispositionAction.BLOCK);
        assertThat(seedResult.highestScore()).isEqualTo(0.95);
        assertThat(seedResult.processedContent()).isNull();
        assertThat(seedResult.findings()).hasSize(2);
        assertThat(seedResult.findings()).allSatisfy(f -> {
            assertThat(f.sensitivityType()).isEqualTo(SensitivityType.EXACT_DATA_MATCH);
            assertThat(f.detectorName()).isEqualTo("edm-bloom-filter");
        });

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
    }
}
