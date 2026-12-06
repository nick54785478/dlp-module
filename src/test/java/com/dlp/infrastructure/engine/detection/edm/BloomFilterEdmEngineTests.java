package com.dlp.infrastructure.engine.detection.edm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.edm.model.EdmIndexSpec;
import com.dlp.infrastructure.engine.detection.edm.support.EdmTokenNormalizer;
import com.dlp.infrastructure.engine.detection.edm.support.EdmTokenizer;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@link BloomFilterEdmEngine}、{@link EdmTokenNormalizer} 與 {@link EdmTokenizer} 單元測試。
 * <p>
 * 驗證 Guava {@code BloomFilter} + Salted SHA-256 精準比對、防全形／大小寫／分隔符繞過正規化、
 * 零明文預先雜湊指紋載入、選配中文 N-gram 滑動視窗與原子熱重載行為（零遮罩引擎相依）。
 */
class BloomFilterEdmEngineTests {

    private static final String TEST_SALT = "unit-test-enterprise-salt-2026";

    private static EdmIndexSpec defaultConfig(boolean enabled, boolean enableCjkNgram) {
        return new EdmIndexSpec(
                enabled,
                TEST_SALT,
                1000L,
                0.001,
                true,
                0.95,
                6,
                true,
                enableCjkNgram,
                2,
                4
        );
    }

    /**
     * Feature: L1 企業精準名單比對（英數識別碼、Email 與中英混排邊界）
     * Scenario: 名單內含 VIP 身分證、Email 與企業專屬編號時，應精準命中且還原原文半開區間，未列名項目零誤報
     *   Given 一組載入 VIP 身分證、Email 與客編 VIP-2026-88991 的 BloomFilterEdmEngine
     *   When 掃描中英緊鄰之文本（含列名項目與未列名普通編號）
     *   Then 僅列名之 3 筆命中、detectorName 為 edm-bloom-filter、分數為 0.95 且半開區間精準對齊原文
     */
    @Test
    void shouldDetectExactListedIdentifiersAdjacentToChineseWithZeroFalsePositives() {
        BloomFilterEdmEngine engine = new BloomFilterEdmEngine(
                defaultConfig(true, false),
                List.of(),
                List.of("A123456789", "vip.ceo@corp.tw", "VIP-2026-88991")
        );

        String content = "高階客戶A123456789（信箱vip.ceo@corp.tw.）專屬編號VIP-2026-88991，非名單B223456782。";
        List<DetectionMatch> matches = engine.scan(content);

        assertThat(matches).hasSize(3);
        assertThat(matches).allSatisfy(m -> {
            assertThat(m.sensitivityType()).isEqualTo(SensitivityType.EXACT_DATA_MATCH);
            assertThat(m.detectorName()).isEqualTo(BloomFilterEdmEngine.DETECTOR_NAME);
            assertThat(m.score().value()).isEqualTo(0.95);
        });
        assertThat(matches)
                .extracting(m -> content.substring(m.span().startIndex(), m.span().endIndex()))
                .containsExactly("A123456789", "vip.ceo@corp.tw", "VIP-2026-88991");
    }

    /**
     * Feature: 統一正規化防變形繞過（NFKC 全形、大小寫與連字號／空白分隔符）
     * Scenario: 攻擊者將 VIP 身分證改為全形或小寫，或將信用卡號改以空白分隔時，仍應命中同一雜湊指紋
     *   Given 名單登錄標準半形大寫身分證 A123456789 與連續 16 碼卡號 4532015112830366
     *   When 掃描含全形「Ａ１２３４５６７８９」、小寫「a123456789」與空白分隔「4532 0151 1283 0366」之文本
     *   Then 三種變形寫法皆全數命中且區間對齊各自原文位置
     */
    @Test
    void shouldResistFullwidthCaseAndSeparatorEvasionViaNormalization() {
        BloomFilterEdmEngine engine = new BloomFilterEdmEngine(
                defaultConfig(true, false),
                List.of(),
                List.of("A123456789", "4532015112830366")
        );

        String content = "全形Ａ１２３４５６７８９、小寫a123456789、卡號4532 0151 1283 0366確認";
        List<DetectionMatch> matches = engine.scan(content);

        assertThat(matches).hasSize(3);
        assertThat(matches)
                .extracting(m -> content.substring(m.span().startIndex(), m.span().endIndex()))
                .containsExactly("Ａ１２３４５６７８９", "a123456789", "4532 0151 1283 0366");
    }

    /**
     * Feature: 零明文預先雜湊指紋匯入（防來源明文接觸 DLP）
     * Scenario: 僅傳入來源端預先加鹽計算的 SHA-256 指紋時應能正常命中，非法指紋格式應被拒絕
     *   Given 一筆由外部預先以相同鹽值計算之 64 碼 SHA-256 指紋（完全不傳入明文名單）
     *   When 建立 BloomFilterEdmEngine 並掃描含該客戶編號之文本
     *   Then 精準命中且引擎索引筆數為 1；若傳入非法長度指紋則拋出 IllegalArgumentException
     */
    @Test
    void shouldMatchUsingOnlyPrehashedFingerprintsAndRejectInvalidHashes() {
        String prehashed = EdmTokenNormalizer.fingerprintRaw("VIP-SECRET-9988", TEST_SALT, true);
        assertThat(prehashed).hasSize(64);

        BloomFilterEdmEngine engine = new BloomFilterEdmEngine(
                defaultConfig(true, false),
                List.of(prehashed),
                List.of()
        );

        assertThat(engine.indexedRecordCount()).isEqualTo(1);
        List<DetectionMatch> matches = engine.scan("匯出標的：VIP-SECRET-9988 報表");
        assertThat(matches).hasSize(1);
        assertThat("匯出標的：VIP-SECRET-9988 報表"
                .substring(matches.get(0).span().startIndex(), matches.get(0).span().endIndex()))
                .isEqualTo("VIP-SECRET-9988");

        assertThatThrownBy(() -> new BloomFilterEdmEngine(
                defaultConfig(true, false),
                List.of("not-a-valid-sha256"),
                List.of()
        )).isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * Feature: 選配中文滑動視窗（CJK N-gram）精準比對
     * Scenario: 啟用 enableCjkNgram 時，應能自純中文段落中命中名單內之 VIP 中文姓名
     *   Given 一組啟用 enableCjkNgram 且載入「陳大文」指紋之 EDM 引擎
     *   When 掃描純中文句子「本日預計拜訪貴賓陳大文先生討論合約」
     *   Then 精準命中「陳大文」並回傳對應區間
     */
    @Test
    void shouldMatchChineseVipNamesWhenCjkNgramEnabled() {
        BloomFilterEdmEngine engine = new BloomFilterEdmEngine(
                defaultConfig(true, true),
                List.of(),
                List.of("陳大文")
        );

        String content = "本日預計拜訪貴賓陳大文先生討論合約";
        List<DetectionMatch> matches = engine.scan(content);

        assertThat(matches).hasSize(1);
        assertThat(content.substring(matches.get(0).span().startIndex(), matches.get(0).span().endIndex()))
                .isEqualTo("陳大文");
    }

    /**
     * Feature: 無鎖原子熱重載與停用短路行為
     * Scenario: 呼叫 reload 切換名單快照後應立即生效；引擎停用或空名單時應安全回傳空清單
     *   Given 一組初始載入舊客編之 EDM 引擎與一組停用狀態之 EDM 引擎
     *   When 呼叫 reload 替換為新客編並掃描新舊客編
     *   Then 舊客編不再命中、新客編立即命中，且停用引擎恆回傳空清單
     */
    @Test
    void shouldSupportAtomicReloadAndShortCircuitWhenDisabledOrEmpty() {
        BloomFilterEdmEngine engine = new BloomFilterEdmEngine(
                defaultConfig(true, false),
                List.of(),
                List.of("OLD-VIP-0001")
        );
        assertThat(engine.scan("案號 OLD-VIP-0001")).hasSize(1);

        engine.reload(List.of(), List.of("NEW-VIP-0002"));
        assertThat(engine.scan("案號 OLD-VIP-0001")).isEmpty();
        assertThat(engine.scan("案號 NEW-VIP-0002")).hasSize(1);

        BloomFilterEdmEngine disabled = new BloomFilterEdmEngine(
                defaultConfig(false, false),
                List.of(),
                List.of("NEW-VIP-0002")
        );
        assertThat(disabled.scan("案號 NEW-VIP-0002")).isEmpty();
        assertThat(disabled.scan("")).isEmpty();
    }
}
