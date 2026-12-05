package com.dlp.infrastructure.engine.masking;

import static org.assertj.core.api.Assertions.assertThat;

import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@link DataMaskingEngine} 單元測試。
 * <p>
 * 驗證三種無金鑰不可逆遮罩模式、重疊與相鄰區間合併邏輯及中英文混雜文本遮罩正確性。
 */
class DataMaskingEngineTests {

    private final DataMaskingEngine engine = new DataMaskingEngine();

    /**
     * Feature: 無金鑰不可逆遮罩模式
     * Scenario: 針對台灣身分證字號套用 PARTIAL_MASK、FULL_REDACT 與 ONE_WAY_HASH
     *   Given 一段包含台灣身分證字號的繁體中文文字
     *   When 分別套用 PARTIAL_MASK、FULL_REDACT 與 ONE_WAY_HASH 三種模式
     *   Then 輸出結果不得殘留原始明文，且符合對應遮罩格式
     */
    @Test
    void shouldMaskSensitiveSegmentAccordingToMaskingMode() {
        String text = "客戶身分證：A123456789，請核對";
        List<TextSpan> spans = List.of(new TextSpan(6, 16));

        String partial = engine.applyMask(text, spans, MaskingMode.PARTIAL_MASK);
        String redacted = engine.applyMask(text, spans, MaskingMode.FULL_REDACT);
        String hashed = engine.applyMask(text, spans, MaskingMode.ONE_WAY_HASH);

        assertThat(partial).isEqualTo("客戶身分證：A12****789，請核對");
        assertThat(redacted).isEqualTo("客戶身分證：[REDACTED]，請核對");
        assertThat(hashed).startsWith("客戶身分證：[HASH:").endsWith("]，請核對");
        assertThat(hashed).doesNotContain("A123456789");
    }

    /**
     * Feature: 重疊與相鄰區間合併
     * Scenario: 當多個偵測器回報重疊與相鄰字元區間時應合併後一次替換
     *   Given 兩個互相重疊的區間與一個相鄰區間
     *   When 執行 FULL_REDACT 遮罩
     *   Then 區間會被安全合併而不發生索引偏移或重複替換錯誤
     */
    @Test
    void shouldMergeOverlappingAndAdjacentSpansSafely() {
        String text = "prefix-SECRET123456-suffix";
        List<TextSpan> overlapping = List.of(
                new TextSpan(10, 19),
                new TextSpan(7, 14),
                new TextSpan(19, 19)
        );

        String masked = engine.applyMask(text, overlapping, MaskingMode.FULL_REDACT);

        assertThat(masked).isEqualTo("prefix-[REDACTED]-suffix");
    }

    /**
     * Feature: 統一證據片段去敏規則（零明文稽核）
     * Scenario: 私鑰與連線字串一律全遮蔽，一般個資與敏感詞典採分級部分遮罩
     *   Given 私鑰標頭、資料庫連線字串、台灣身分證字號與短敏感詞「極機密」
     *   When 呼叫 buildMaskedSnippet 產生稽核證據片段
     *   Then 私鑰與連線字串回傳 [REDACTED]，身分證與敏感詞回傳對應部分遮罩格式且不含明文
     */
    @Test
    void shouldBuildZeroPlaintextEvidenceSnippetsBySensitivityType() {
        assertThat(engine.buildMaskedSnippet(SensitivityType.PRIVATE_KEY, "-----BEGIN RSA PRIVATE KEY-----"))
                .isEqualTo("PRIVATE_KEY:[REDACTED]");
        assertThat(engine.buildMaskedSnippet(SensitivityType.CONNECTION_STRING, "jdbc:postgresql://10.0.0.5:5432/prod"))
                .isEqualTo("CONNECTION_STRING:[REDACTED]");
        assertThat(engine.buildMaskedSnippet(SensitivityType.TW_NATIONAL_ID, "A123456789"))
                .isEqualTo("TW_NATIONAL_ID:A12****789");
        assertThat(engine.buildMaskedSnippet(SensitivityType.CUSTOM_KEYWORD, "極機密"))
                .isEqualTo("CUSTOM_KEYWORD:***");
    }
}
