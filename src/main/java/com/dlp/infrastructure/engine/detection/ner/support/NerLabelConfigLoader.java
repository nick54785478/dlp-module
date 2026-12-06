package com.dlp.infrastructure.engine.detection.ner.support;

import com.dlp.infrastructure.persistence.converter.StringListJsonConverter;
import com.dlp.infrastructure.persistence.converter.StringObjectMapJsonConverter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * 本地 NER 模型標籤定義載入器（Pure Java Support，零第三方 JSON 框架耦合）。
 * <p>
 * 支援直接讀取三種常見 HuggingFace／自訂標籤格式，免去維運人員手動轉檔成本：
 * <ol>
 *   <li>純 JSON 陣列（例如 {@code ["O", "B-PER", "I-PER", "B-LOC", "I-LOC"]}）</li>
 *   <li>扁平 {@code id2label} JSON 物件（例如 {@code {"0": "O", "1": "B-PER", "2": "I-PER"}}）</li>
 *   <li>標準 HuggingFace {@code config.json}（內含 {@code "id2label": {"0": "O", ...}} 欄位）</li>
 * </ol>
 */
public final class NerLabelConfigLoader {

    private static final StringListJsonConverter LIST_CONVERTER = new StringListJsonConverter();
    private static final StringObjectMapJsonConverter MAP_CONVERTER = new StringObjectMapJsonConverter();

    private NerLabelConfigLoader() {
    }

    /**
     * 自指定檔案路徑讀取並解析有序之 NER 標籤清單（索引即為模型輸出 Logits 之類別編號）。
     *
     * @param labelsFile 標籤定義檔或 HuggingFace {@code config.json} 路徑
     * @return 不可變之有序標籤清單
     * @throws IOException              當檔案讀取失敗時拋出
     * @throws IllegalArgumentException 當 JSON 格式不合法或缺少有效標籤時拋出
     */
    public static List<String> loadFromFile(Path labelsFile) throws IOException {
        Objects.requireNonNull(labelsFile, "labelsFile must not be null");
        String content = Files.readString(labelsFile, StandardCharsets.UTF_8);
        return parseJson(content);
    }

    /**
     * 自 JSON 字串解析有序之 NER 標籤清單。
     *
     * @param jsonContent 標籤定義 JSON 內容
     * @return 不可變之有序標籤清單
     * @throws IllegalArgumentException 當 JSON 格式非法或無法解析出任何標籤時拋出
     */
    public static List<String> parseJson(String jsonContent) {
        if (jsonContent == null || jsonContent.isBlank()) {
            throw new IllegalArgumentException("NER labels JSON must not be null or blank");
        }
        String trimmed = jsonContent.trim();
        if (trimmed.startsWith("[")) {
            return parseLabelArray(trimmed);
        }
        if (trimmed.startsWith("{")) {
            return parseLabelObject(trimmed);
        }
        throw new IllegalArgumentException("Unsupported NER labels JSON format; expected array or object");
    }

    private static List<String> parseLabelArray(String jsonArray) {
        List<String> labels = LIST_CONVERTER.convertToEntityAttribute(jsonArray);
        if (labels.isEmpty()) {
            throw new IllegalArgumentException("NER labels array must not be empty");
        }
        return List.copyOf(labels);
    }

    private static List<String> parseLabelObject(String jsonObject) {
        Map<String, Object> root = MAP_CONVERTER.convertToEntityAttribute(jsonObject);
        Object nestedId2Label = root.get("id2label");
        Map<?, ?> rawMapping = (nestedId2Label instanceof Map<?, ?> nested) ? nested : root;
        return extractOrderedLabels(rawMapping);
    }

    private static List<String> extractOrderedLabels(Map<?, ?> rawMapping) {
        TreeMap<Integer, String> ordered = new TreeMap<>();
        for (Map.Entry<?, ?> entry : rawMapping.entrySet()) {
            int index = parseLabelIndex(String.valueOf(entry.getKey()));
            String label = entry.getValue() == null ? "" : String.valueOf(entry.getValue()).trim();
            if (label.isEmpty()) {
                throw new IllegalArgumentException("NER label at index " + index + " must not be blank");
            }
            ordered.put(index, label);
        }
        if (ordered.isEmpty()) {
            throw new IllegalArgumentException("NER id2label mapping must not be empty");
        }
        int expectedSize = ordered.lastKey() + 1;
        List<String> result = new ArrayList<>(expectedSize);
        for (int i = 0; i < expectedSize; i++) {
            String label = ordered.get(i);
            if (label == null) {
                throw new IllegalArgumentException("Missing contiguous NER label index: " + i);
            }
            result.add(label);
        }
        return List.copyOf(result);
    }

    private static int parseLabelIndex(String rawKey) {
        try {
            int index = Integer.parseInt(rawKey.trim());
            if (index < 0) {
                throw new IllegalArgumentException("NER label index must be non-negative: " + rawKey);
            }
            return index;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid numeric NER label index: " + rawKey, ex);
        }
    }
}
