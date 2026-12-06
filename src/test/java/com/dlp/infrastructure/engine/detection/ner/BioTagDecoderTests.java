package com.dlp.infrastructure.engine.detection.ner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.engine.detection.ner.model.NerModelSpec;
import com.dlp.infrastructure.engine.detection.ner.model.TokenSpan;
import com.dlp.infrastructure.engine.detection.ner.support.BioTagDecoder;
import com.dlp.infrastructure.engine.detection.ner.support.NerLabelConfigLoader;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * {@link BioTagDecoder} 與 {@link NerLabelConfigLoader} 單元測試（P4-14）。
 * <p>
 * 驗證 BIO／BIOES 實體合併、Softmax 分數計算、策略分類過濾、滑動視窗重疊去重，
 * 以及三種 HuggingFace／自訂標籤 JSON 格式解析。
 */
class BioTagDecoderTests {

    /**
     * Feature: Transformer BIO/BIOES 標籤解碼與多實體區間合併
     * Scenario: 當模型輸出包含人名（PER）、地址（LOC）與機構名（ORG）之 Logits 時應正確合併字元區間並套用分類與門檻過濾
     *   Given 文本 "聯絡人陳大文住台北市信義區，任職台積電" 與對應每個字元 Token 之模擬 Logits
     *   When 呼叫 BioTagDecoder.decodeWindow 且僅啟用 PERSON_NAME 與 ADDRESS（minConfidence=0.70）
     *   Then 應準確回傳 "陳大文" (PERSON_NAME) 與 "台北市信義區" (ADDRESS)，並過濾未啟用的 ORGANIZATION
     */
    @Test
    void shouldDecodeBioSpansFilterEnabledTypesAndApplyMinConfidence() {
        String content = "聯絡人陳大文住台北市信義區，任職台積電";
        // 標籤索引：0=O, 1=B-PER, 2=I-PER, 3=B-LOC, 4=I-LOC, 5=B-ORG, 6=I-ORG
        List<String> idToLabel = List.of("O", "B-PER", "I-PER", "B-LOC", "I-LOC", "B-ORG", "I-ORG");

        // 建立 [CLS] + 逐字 Token + [SEP]
        List<TokenSpan> spans = new ArrayList<>();
        spans.add(new TokenSpan(0, 0, true));
        for (int i = 0; i < content.length(); i++) {
            spans.add(new TokenSpan(i, i + 1, false));
        }
        spans.add(new TokenSpan(0, 0, true));

        float[][] logits = new float[spans.size()][idToLabel.size()];
        for (int i = 0; i < spans.size(); i++) {
            logits[i][0] = 6.0f; // 預設高信心 O
        }
        // "陳大文" -> indices 3, 4, 5（在 spans 中 +1 為 4, 5, 6）
        setHighLogit(logits[4], 1, 8.0f);
        setHighLogit(logits[5], 2, 8.0f);
        setHighLogit(logits[6], 2, 8.0f);
        // "台北市信義區" -> indices 7..12（在 spans 中 +1 為 8..13）
        setHighLogit(logits[8], 3, 8.0f);
        for (int s = 9; s <= 13; s++) {
            setHighLogit(logits[s], 4, 8.0f);
        }
        // "台積電" -> indices 16..18（在 spans 中 +1 為 17..19）
        setHighLogit(logits[17], 5, 8.0f);
        setHighLogit(logits[18], 6, 8.0f);
        setHighLogit(logits[19], 6, 8.0f);

        Set<SensitivityType> enabledTypes = EnumSet.of(SensitivityType.PERSON_NAME, SensitivityType.ADDRESS);
        List<DetectionMatch> matches = BioTagDecoder.decodeWindow(
                content,
                logits,
                spans,
                idToLabel,
                NerModelSpec.defaultLabelMapping(),
                enabledTypes,
                0.70,
                OnnxNerDetectionEngine.DETECTOR_NAME
        );

        assertThat(matches).hasSize(2);
        DetectionMatch person = matches.get(0);
        assertThat(person.sensitivityType()).isEqualTo(SensitivityType.PERSON_NAME);
        assertThat(content.substring(person.span().startIndex(), person.span().endIndex())).isEqualTo("陳大文");
        assertThat(person.score().value()).isGreaterThan(0.95);
        assertThat(person.detectorName()).isEqualTo(OnnxNerDetectionEngine.DETECTOR_NAME);

        DetectionMatch address = matches.get(1);
        assertThat(address.sensitivityType()).isEqualTo(SensitivityType.ADDRESS);
        assertThat(content.substring(address.span().startIndex(), address.span().endIndex())).isEqualTo("台北市信義區");
    }

    /**
     * Feature: 長文本滑動視窗重疊區間去重
     * Scenario: 相鄰視窗在重疊區域辨識出重疊實體時應保留信心分數較高者並依位置排序輸出
     *   Given 三筆候選命中，其中兩筆在 [10, 15) 與 [10, 16) 重疊且分數分別為 0.78 與 0.94
     *   When 呼叫 BioTagDecoder.deduplicateOverlaps
     *   Then 應淘汰較低分重疊項目，保留 0.94 之命中與另一獨立區間並依起點升冪排序
     */
    @Test
    void shouldDeduplicateOverlappingWindowMatchesKeepingHighestConfidence() {
        DetectionMatch lowerOverlap = new DetectionMatch(
                SensitivityType.ADDRESS, new TextSpan(10, 15), new ConfidenceScore(0.78), "ner-onnx");
        DetectionMatch higherOverlap = new DetectionMatch(
                SensitivityType.ADDRESS, new TextSpan(10, 16), new ConfidenceScore(0.94), "ner-onnx");
        DetectionMatch independent = new DetectionMatch(
                SensitivityType.PERSON_NAME, new TextSpan(2, 5), new ConfidenceScore(0.88), "ner-onnx");

        List<DetectionMatch> deduped = BioTagDecoder.deduplicateOverlaps(
                List.of(lowerOverlap, higherOverlap, independent));

        assertThat(deduped).containsExactly(independent, higherOverlap);
    }

    /**
     * Feature: 多格式 NER 標籤定義 JSON 載入（陣列 / 扁平 id2label / HuggingFace config.json）
     * Scenario: 解析三種標準標籤格式皆應還原正確有序標籤清單，缺號索引則拋出例外
     *   Given JSON 陣列、扁平 id2label 物件與內含 id2label 的 HuggingFace config.json
     *   When 呼叫 NerLabelConfigLoader.parseJson
     *   Then 三種格式皆正確還原 ["O", "B-PER", "I-PER"]，非連續索引拋出 IllegalArgumentException
     */
    @Test
    void shouldParseArrayFlatMapAndHuggingFaceConfigJsonFormats() {
        List<String> fromArray = NerLabelConfigLoader.parseJson("[\"O\", \"B-PER\", \"I-PER\"]");
        List<String> fromFlatMap = NerLabelConfigLoader.parseJson("{\"2\": \"I-PER\", \"0\": \"O\", \"1\": \"B-PER\"}");
        List<String> fromHfConfig = NerLabelConfigLoader.parseJson(
                "{\"model_type\": \"bert\", \"id2label\": {\"0\": \"O\", \"1\": \"B-PER\", \"2\": \"I-PER\"}}");

        assertThat(fromArray).containsExactly("O", "B-PER", "I-PER");
        assertThat(fromFlatMap).containsExactly("O", "B-PER", "I-PER");
        assertThat(fromHfConfig).containsExactly("O", "B-PER", "I-PER");

        assertThatThrownBy(() -> NerLabelConfigLoader.parseJson("{\"0\": \"O\", \"2\": \"B-PER\"}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Missing contiguous NER label index: 1");
    }

    private static void setHighLogit(float[] row, int targetIdx, float value) {
        for (int i = 0; i < row.length; i++) {
            row[i] = 0.0f;
        }
        row[targetIdx] = value;
    }
}
