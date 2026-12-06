package com.dlp.config.properties;

import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.ner.model.NerModelSpec;
import com.dlp.infrastructure.engine.detection.ner.model.NerModelSpec.MissingModelBehavior;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * L2 本地端 ONNX NER 命名實體辨識外部化屬性配置（Configuration Layer）。
 * <p>
 * 綁定 {@code dlp.ner.*} 設定，預設為關閉狀態（{@code enabled = false}），
 * 確保純 L1 環境完全零原生函式庫與記憶體負擔；啟用時可透過環境變數或 YAML 指定本地
 * {@code .onnx}、{@code tokenizer.json}、{@code labels.json / config.json} 路徑與標籤映射。
 */
@ConfigurationProperties(prefix = "dlp.ner")
public class DlpNerProperties {

    /** 是否啟用 L2 本地 ONNX NER 引擎（預設關閉） */
    private boolean enabled = false;

    /** ONNX 模型權重檔本機路徑（.onnx） */
    private String modelPath = "./models/ner/model.onnx";

    /** HuggingFace 分詞器檔案本機路徑（tokenizer.json） */
    private String tokenizerPath = "./models/ner/tokenizer.json";

    /** BIO 標籤定義檔路徑（支援 JSON 陣列、id2label 物件或 HuggingFace config.json） */
    private String labelsPath = "./models/ner/labels.json";

    /** 單一滑動視窗最大 Token 序列長度（預設 512） */
    private int maxSequenceLength = 512;

    /** 長文本滑動視窗重疊 Token 數（預設 64） */
    private int chunkStride = 64;

    /** 實體輸出最低信心分數門檻（0.0 ~ 1.0，預設 0.70） */
    private double minConfidence = 0.70;

    /** ONNX Runtime CPU 推論內部執行緒數（預設 2） */
    private int intraOpNumThreads = 2;

    /** 找不到模型檔或分詞器檔時的啟動行為（預設 FALLBACK_NOOP） */
    private MissingModelBehavior missingModelBehavior = MissingModelBehavior.FALLBACK_NOOP;

    /** 模型實體代碼至 DLP {@link SensitivityType} 之對照映射表 */
    private Map<String, SensitivityType> labelMapping = new LinkedHashMap<>(NerModelSpec.defaultLabelMapping());

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getModelPath() {
        return modelPath;
    }

    public void setModelPath(String modelPath) {
        this.modelPath = modelPath;
    }

    public String getTokenizerPath() {
        return tokenizerPath;
    }

    public void setTokenizerPath(String tokenizerPath) {
        this.tokenizerPath = tokenizerPath;
    }

    public String getLabelsPath() {
        return labelsPath;
    }

    public void setLabelsPath(String labelsPath) {
        this.labelsPath = labelsPath;
    }

    public int getMaxSequenceLength() {
        return maxSequenceLength;
    }

    public void setMaxSequenceLength(int maxSequenceLength) {
        this.maxSequenceLength = maxSequenceLength;
    }

    public int getChunkStride() {
        return chunkStride;
    }

    public void setChunkStride(int chunkStride) {
        this.chunkStride = chunkStride;
    }

    public double getMinConfidence() {
        return minConfidence;
    }

    public void setMinConfidence(double minConfidence) {
        this.minConfidence = minConfidence;
    }

    public int getIntraOpNumThreads() {
        return intraOpNumThreads;
    }

    public void setIntraOpNumThreads(int intraOpNumThreads) {
        this.intraOpNumThreads = intraOpNumThreads;
    }

    public MissingModelBehavior getMissingModelBehavior() {
        return missingModelBehavior;
    }

    public void setMissingModelBehavior(MissingModelBehavior missingModelBehavior) {
        this.missingModelBehavior = missingModelBehavior;
    }

    public Map<String, SensitivityType> getLabelMapping() {
        return labelMapping;
    }

    public void setLabelMapping(Map<String, SensitivityType> labelMapping) {
        this.labelMapping = labelMapping == null
                ? new LinkedHashMap<>(NerModelSpec.defaultLabelMapping())
                : new LinkedHashMap<>(labelMapping);
    }
}
