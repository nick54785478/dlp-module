package com.dlp.infrastructure.engine.detection.pattern;

import static org.assertj.core.api.Assertions.assertThat;

import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.pattern.validator.support.PatternChecksumValidators;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * {@link Re2jPatternDetectionEngine} 與 {@link PatternChecksumValidators} 單元測試。
 * <p>
 * 驗證台灣在地化個資、2023 新制公司統編、信用卡 Luhn、高熵憑證與上下文視窗加權評分行為（零遮罩引擎相依）。
 */
class Re2jPatternDetectionEngineTests {

    private final Re2jPatternDetectionEngine engine = new Re2jPatternDetectionEngine();

    /**
     * Feature: 台灣身分證與居留證檢核碼驗證及上下文加權
     * Scenario: 合法檢核碼應命中且具上下文關鍵字時提升至最高分，非法檢核碼應被淘汰
     *   Given 一段含合法身分證（緊鄰中文）、非法檢核碼身分證與合法新式居留證之文本
     *   When 執行 L1 規則掃描
     *   Then 僅合法證號被偵測出、區間精準對齊且具備上下文者獲得加權滿分
     */
    @Test
    void shouldDetectValidTaiwanIdsAndRejectInvalidChecksum() {
        String text = "身分證A123456789確認，假號碼A123456788略過，居留證A800000014";
        List<DetectionMatch> matches = engine.scan(
                text,
                Set.of(SensitivityType.TW_NATIONAL_ID, SensitivityType.TW_RESIDENT_CERTIFICATE)
        );

        assertThat(matches).hasSize(2);
        DetectionMatch nationalId = matches.stream()
                .filter(f -> f.sensitivityType() == SensitivityType.TW_NATIONAL_ID)
                .findFirst()
                .orElseThrow();
        assertThat(nationalId.score().value()).isEqualTo(1.0);
        assertThat(text.substring(nationalId.span().startIndex(), nationalId.span().endIndex()))
                .isEqualTo("A123456789");

        DetectionMatch residentCert = matches.stream()
                .filter(f -> f.sensitivityType() == SensitivityType.TW_RESIDENT_CERTIFICATE)
                .findFirst()
                .orElseThrow();
        assertThat(residentCert.score().value()).isEqualTo(1.0);
        assertThat(text.substring(residentCert.span().startIndex(), residentCert.span().endIndex()))
                .isEqualTo("A800000014");
    }

    /**
     * Feature: 台灣統一編號（財政部 2023 新制）與上下文防誤報評分
     * Scenario: 無上下文的 8 碼統編分數低於遮罩門檻，出現「統編」上下文時分數顯著提升
     *   Given 兩段包含合法 8 碼統一編號的文本（一段無上下文、一段含「統編」字樣）及一組第 7 碼為 7 之新制統編
     *   When 執行 L1 規則掃描
     *   Then 合法統編皆通過 2023 新制校驗，且有上下文關鍵字時分數高於無上下文情境
     */
    @Test
    void shouldValidateTaiwanUnifiedBusinessNoWith2023RuleAndContextBoost() {
        assertThat(PatternChecksumValidators.isValidTaiwanUnifiedBusinessNo("24536806")).isTrue();
        assertThat(PatternChecksumValidators.isValidTaiwanUnifiedBusinessNo("10458574")).isTrue();
        assertThat(PatternChecksumValidators.isValidTaiwanUnifiedBusinessNo("12345678")).isFalse();

        List<DetectionMatch> withoutContext = engine.scan(
                "訂單序號 24536806 已成立",
                Set.of(SensitivityType.TW_UNIFIED_BUSINESS_NO)
        );
        List<DetectionMatch> withContext = engine.scan(
                "開立發票統編24536806請確認",
                Set.of(SensitivityType.TW_UNIFIED_BUSINESS_NO)
        );

        assertThat(withoutContext).hasSize(1);
        assertThat(withoutContext.get(0).score().value()).isEqualTo(0.6);
        assertThat(withContext).hasSize(1);
        assertThat(withContext.get(0).score().value()).isEqualTo(0.95);
    }

    /**
     * Feature: 金融卡號 Luhn 驗證與開發憑證資訊熵過濾
     * Scenario: 通過 Luhn 校驗的卡號與高熵 API Key 應被偵測，低熵假金鑰與非法卡號應被排除
     *   Given 包含合法卡號、非法卡號、高熵 OpenAI 風格金鑰與低熵重複字元假金鑰之文本
     *   When 執行 L1 規則掃描
     *   Then 僅合法卡號與高熵金鑰命中，且私有 IP 命中但公網 IP 不命中
     */
    @Test
    void shouldDetectLuhnCreditCardHighEntropyApiKeyAndPrivateIpv4() {
        String text = "卡號 4532-0151-1283-0366 假卡 4532-0151-1283-0365 "
                + "key=sk-proj9X4kL2mN8pQ1rS7tV3wZ6yB0cD5fG "
                + "dummy=sk-aaaaaaaaaaaaaaaaaaaaaaaaaa "
                + "內網 10.20.30.40 公網 8.8.8.8";

        List<DetectionMatch> matches = engine.scan(
                text,
                Set.of(SensitivityType.CREDIT_CARD, SensitivityType.API_KEY, SensitivityType.INTERNAL_IP)
        );

        assertThat(matches).hasSize(3);
        assertThat(matches).extracting(DetectionMatch::sensitivityType)
                .containsExactlyInAnyOrder(
                        SensitivityType.CREDIT_CARD,
                        SensitivityType.API_KEY,
                        SensitivityType.INTERNAL_IP
                );
    }
}
