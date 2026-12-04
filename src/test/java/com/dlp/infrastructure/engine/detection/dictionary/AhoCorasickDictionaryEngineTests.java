package com.dlp.infrastructure.engine.detection.dictionary;

import static org.assertj.core.api.Assertions.assertThat;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@link AhoCorasickDictionaryEngine} 單元測試。
 * <p>
 * 驗證 Aho-Corasick 多關鍵字中英文不分大小寫比對、重疊詞彙最長優先匹配、
 * 半開區間 {@code [startIndex, endIndex)} 精準定位與去敏證據產出。
 */
class AhoCorasickDictionaryEngineTests {

    private final DataMaskingEngine maskingEngine = new DataMaskingEngine();

    /**
     * Feature: L1 敏感詞典多關鍵字掃描
     * Scenario: 同時命中高風險機密標記與一般英文機密關鍵字（不分大小寫）且各自套用正確分數
     *   Given 已預編譯「極機密」(0.95)、「內部機密」(0.75) 與「STRICTLY CONFIDENTIAL」(0.95) 之自動機
     *   When 掃描同時包含「極機密」與小寫「strictly confidential」的混合文本
     *   Then 兩筆關鍵字皆精準命中、半開區間可還原原文位置、分別套用 0.95 分數且 maskedSnippet 不含原始完整關鍵字
     */
    @Test
    void shouldDetectMultipleChineseAndCaseInsensitiveEnglishKeywordsWithExactSpans() {
        AhoCorasickDictionaryEngine engine = new AhoCorasickDictionaryEngine(
                true,
                0.75,
                List.of(
                        new DictionaryKeywordSpec("極機密", 0.95),
                        new DictionaryKeywordSpec("內部機密", 0.75),
                        new DictionaryKeywordSpec("STRICTLY CONFIDENTIAL", 0.95)
                ),
                maskingEngine
        );

        String content = "本文件標記為極機密，對外請勿轉發（strictly confidential）。";
        List<DetectionFindingGottenResult> findings = engine.scan(content);

        assertThat(findings).hasSize(2);

        DetectionFindingGottenResult first = findings.get(0);
        assertThat(first.sensitivityType()).isEqualTo(SensitivityType.CUSTOM_KEYWORD);
        assertThat(first.detectorName()).isEqualTo(AhoCorasickDictionaryEngine.DETECTOR_NAME);
        assertThat(first.score().value()).isEqualTo(0.95);
        assertThat(content.substring(first.span().startIndex(), first.span().endIndex())).isEqualTo("極機密");
        assertThat(first.maskedSnippet()).doesNotContain("極機密");

        DetectionFindingGottenResult second = findings.get(1);
        assertThat(second.score().value()).isEqualTo(0.95);
        assertThat(content.substring(second.span().startIndex(), second.span().endIndex()))
                .isEqualTo("strictly confidential");
        assertThat(second.maskedSnippet()).doesNotContain("strictly confidential");
    }

    /**
     * Feature: 敏感詞典重疊詞彙最長匹配原則
     * Scenario: 當詞典同時包含「機密」與「最高機密」時，掃描「最高機密」僅應回報最長詞彙避免重複告警
     *   Given 詞典同時註冊「機密」(0.70) 與「最高機密」(0.95)
     *   When 掃描包含「最高機密」的文本
     *   Then 僅產出 1 筆命中「最高機密」且信心分數為 0.95
     */
    @Test
    void shouldPreferLongestNonOverlappingKeywordMatch() {
        AhoCorasickDictionaryEngine engine = new AhoCorasickDictionaryEngine(
                true,
                0.70,
                List.of(
                        new DictionaryKeywordSpec("機密", 0.70),
                        new DictionaryKeywordSpec("最高機密", 0.95)
                ),
                maskingEngine
        );

        String content = "此為最高機密計畫書";
        List<DetectionFindingGottenResult> findings = engine.scan(content);

        assertThat(findings).hasSize(1);
        assertThat(content.substring(findings.get(0).span().startIndex(), findings.get(0).span().endIndex()))
                .isEqualTo("最高機密");
        assertThat(findings.get(0).score().value()).isEqualTo(0.95);
    }

    /**
     * Feature: 詞典引擎停用或空輸入短路行為
     * Scenario: 引擎停用或待檢文本為空時不應拋出例外並回傳空清單
     *   Given 一組停用狀態之 AhoCorasickDictionaryEngine
     *   When 傳入含敏感詞彙或空字串進行掃描
     *   Then 皆安全回傳空清單
     */
    @Test
    void shouldReturnEmptyWhenEngineDisabledOrContentEmpty() {
        AhoCorasickDictionaryEngine disabledEngine = new AhoCorasickDictionaryEngine(
                false,
                0.75,
                List.of(new DictionaryKeywordSpec("極機密", 0.95)),
                maskingEngine
        );

        assertThat(disabledEngine.scan("這是極機密文件")).isEmpty();
        assertThat(disabledEngine.scan("")).isEmpty();
        assertThat(disabledEngine.scan(null)).isEmpty();
    }
}
