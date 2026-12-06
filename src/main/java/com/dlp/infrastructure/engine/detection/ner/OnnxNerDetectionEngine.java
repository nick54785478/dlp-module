package com.dlp.infrastructure.engine.detection.ner;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.djl.huggingface.tokenizers.jni.CharSpan;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.infrastructure.engine.detection.ner.model.NerModelSpec;
import com.dlp.infrastructure.engine.detection.ner.model.NerModelSpec.MissingModelBehavior;
import com.dlp.infrastructure.engine.detection.ner.model.TokenSpan;
import com.dlp.infrastructure.engine.detection.ner.support.BioTagDecoder;
import com.dlp.infrastructure.engine.detection.ner.support.NerLabelConfigLoader;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * L2 本地端命名實體辨識（NER）引擎（ONNX Runtime Java + DJL HuggingFace Tokenizers）。
 * <p>
 * 於同一個 Spring Boot JVM 行程內直接以 CPU 載入本地 BIO Token Classification ONNX 模型，
 * <strong>無需額外 Python 環境或外部推論中間件</strong>，辨識規則引擎難以覆蓋的非結構化
 * {@code PERSON_NAME}、{@code ADDRESS} 與 {@code ORGANIZATION}：
 * <ol>
 *   <li><strong>零風險預設與缺檔降級</strong>：當 {@code enabled = false} 時完全不載入原生函式庫；
 *       若找不到模型檔且設定 {@link MissingModelBehavior#FALLBACK_NOOP}，自動降級回傳空清單不阻斷啟動。</li>
 *   <li><strong>長文本滑動視窗與精準座標對齊</strong>：透過 DJL {@link HuggingFaceTokenizer} 啟用
 *       {@code maxLength} 與 {@code stride} 溢出視窗並保留原始字元區間（{@link CharSpan}），
 *       跨視窗去重後輸出純 {@link DetectionMatch}（零耦合遮罩引擎）。</li>
 *   <li><strong>原生資源安全釋放</strong>：每次推論之輸入／輸出 {@link OnnxTensor} 均即時釋放，
 *       並實作 {@link AutoCloseable} 於應用關閉時釋放 {@link OrtSession} 與分詞器。</li>
 * </ol>
 */
public class OnnxNerDetectionEngine implements AutoCloseable {

    /** 本偵測器識別名稱（寫入去敏稽核明細便於來源歸因） */
    public static final String DETECTOR_NAME = "ner-onnx";

    private static final Logger log = LoggerFactory.getLogger(OnnxNerDetectionEngine.class);
    private static final String INPUT_IDS = "input_ids";
    private static final String ATTENTION_MASK = "attention_mask";
    private static final String TOKEN_TYPE_IDS = "token_type_ids";

    private final NerModelSpec config;
    private final boolean active;
    private final List<String> idToLabel;
    private final HuggingFaceTokenizer tokenizer;
    private final OrtEnvironment environment;
    private final OrtSession session;
    private final boolean requiresTokenTypeIds;

    /**
     * 依據給定組態建立並初始化 L2 本地 ONNX NER 偵測引擎。
     *
     * @param config 不可變 NER 模型組態規格
     * @throws IllegalStateException 當模型檔缺失或載入失敗且設定 {@link MissingModelBehavior#FAIL_FAST} 時拋出
     */
    public OnnxNerDetectionEngine(NerModelSpec config) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        if (!config.enabled()) {
            this.active = false;
            this.idToLabel = List.of();
            this.tokenizer = null;
            this.environment = null;
            this.session = null;
            this.requiresTokenTypeIds = false;
            return;
        }

        InitializedRuntime runtime = initializeRuntime(config);
        this.active = runtime != null;
        this.idToLabel = runtime == null ? List.of() : runtime.idToLabel();
        this.tokenizer = runtime == null ? null : runtime.tokenizer();
        this.environment = runtime == null ? null : runtime.environment();
        this.session = runtime == null ? null : runtime.session();
        this.requiresTokenTypeIds = runtime != null && runtime.requiresTokenTypeIds();
    }

    /**
     * 掃描純文字內容並透過本地 ONNX NER 模型辨識非結構化機敏實體。
     *
     * @param content      待掃描純文字內容
     * @param enabledTypes 策略啟用之非結構化實體分類集合（如 {@code PERSON_NAME}、{@code ADDRESS}、{@code ORGANIZATION}）
     * @return 通過信心門檻且完成跨視窗去重之純命中清單
     */
    public List<DetectionMatch> scan(String content, Set<SensitivityType> enabledTypes) {
        if (!active || content == null || content.isBlank() || enabledTypes == null || enabledTypes.isEmpty()) {
            return List.of();
        }
        Encoding primaryEncoding = tokenizer.encode(content);
        List<Encoding> windows = collectWindows(primaryEncoding);
        List<DetectionMatch> candidates = new ArrayList<>();
        for (Encoding window : windows) {
            candidates.addAll(inferSingleWindow(content, window, enabledTypes));
        }
        return BioTagDecoder.deduplicateOverlaps(candidates);
    }

    /**
     * 查詢本地 ONNX NER 引擎是否已完成載入並處於啟用就緒狀態。
     *
     * @return {@code true} 表示模型與分詞器皆已就緒可執行推論
     */
    public boolean isActive() {
        return active;
    }

    /**
     * 取得模型載入之 BIO 標籤類別總數（未啟用時為 0）。
     *
     * @return 標籤類別數量
     */
    public int labelCount() {
        return idToLabel.size();
    }

    /**
     * 安全釋放 ONNX Runtime {@link OrtSession} 與 DJL {@link HuggingFaceTokenizer} 原生資源。
     */
    @Override
    public void close() {
        if (session != null) {
            try {
                session.close();
            } catch (OrtException ex) {
                log.warn("[DLP-NER] Failed to close OrtSession cleanly: {}", ex.getMessage());
            }
        }
        if (tokenizer != null) {
            tokenizer.close();
        }
    }

    private static InitializedRuntime initializeRuntime(NerModelSpec config) {
        Path modelFile = toPathOrNull(config.modelPath());
        Path tokenizerFile = toPathOrNull(config.tokenizerPath());
        Path labelsFile = toPathOrNull(config.labelsPath());

        String missingAsset = findMissingAsset(modelFile, tokenizerFile, labelsFile);
        if (missingAsset != null) {
            return handleStartupFailure(config, missingAsset, null);
        }

        HuggingFaceTokenizer loadedTokenizer = null;
        OrtSession loadedSession = null;
        try {
            List<String> labels = NerLabelConfigLoader.loadFromFile(labelsFile);
            loadedTokenizer = createTokenizer(tokenizerFile, config);
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
                options.setIntraOpNumThreads(config.intraOpNumThreads());
                loadedSession = env.createSession(modelFile.toAbsolutePath().toString(), options);
            }
            boolean hasTokenTypeIds = loadedSession.getInputNames().contains(TOKEN_TYPE_IDS);
            return new InitializedRuntime(labels, loadedTokenizer, env, loadedSession, hasTokenTypeIds);
        } catch (Exception ex) {
            closeQuietly(loadedSession, loadedTokenizer);
            return handleStartupFailure(config, "Failed to initialize ONNX NER runtime: " + ex.getMessage(), ex);
        }
    }

    private static HuggingFaceTokenizer createTokenizer(Path tokenizerFile, NerModelSpec config) throws IOException {
        Map<String, String> options = Map.of(
                "addSpecialTokens", "true",
                "truncation", "true",
                "padding", "false",
                "maxLength", String.valueOf(config.maxSequenceLength()),
                "stride", String.valueOf(config.chunkStride())
        );
        return HuggingFaceTokenizer.newInstance(tokenizerFile, options);
    }

    private List<DetectionMatch> inferSingleWindow(
            String content,
            Encoding window,
            Set<SensitivityType> enabledTypes
    ) {
        long[] ids = window.getIds();
        if (ids == null || ids.length == 0) {
            return List.of();
        }
        Map<String, OnnxTensor> inputs = new LinkedHashMap<>();
        try {
            inputs.put(INPUT_IDS, OnnxTensor.createTensor(environment, new long[][] { ids }));
            inputs.put(ATTENTION_MASK, OnnxTensor.createTensor(environment, new long[][] { window.getAttentionMask() }));
            if (requiresTokenTypeIds) {
                inputs.put(TOKEN_TYPE_IDS, OnnxTensor.createTensor(environment, new long[][] { window.getTypeIds() }));
            }
            try (OrtSession.Result result = session.run(inputs)) {
                float[][] logits = extractSequenceLogits(result);
                List<TokenSpan> tokenSpans = toTokenSpans(window);
                return BioTagDecoder.decodeWindow(
                        content,
                        logits,
                        tokenSpans,
                        idToLabel,
                        config.labelMapping(),
                        enabledTypes,
                        config.minConfidence(),
                        DETECTOR_NAME
                );
            }
        } catch (OrtException ex) {
            log.warn("[DLP-NER] ONNX inference failed for text window; skipping window: {}", ex.getMessage());
            return List.of();
        } finally {
            for (OnnxTensor tensor : inputs.values()) {
                tensor.close();
            }
        }
    }

    private static float[][] extractSequenceLogits(OrtSession.Result result) throws OrtException {
        if (result == null || result.size() == 0) {
            return new float[0][0];
        }
        OnnxValue output = result.get(0);
        Object rawValue = output.getValue();
        if (rawValue instanceof float[][][] batchLogits && batchLogits.length > 0) {
            return batchLogits[0];
        }
        throw new IllegalStateException("Unexpected ONNX NER output tensor shape; expected float[1][seq][labels]");
    }

    private static List<Encoding> collectWindows(Encoding primary) {
        List<Encoding> windows = new ArrayList<>();
        windows.add(primary);
        Encoding[] overflowing = primary.getOverflowing();
        if (overflowing != null) {
            for (Encoding overflow : overflowing) {
                if (overflow != null) {
                    windows.add(overflow);
                }
            }
        }
        return windows;
    }

    private static List<TokenSpan> toTokenSpans(Encoding encoding) {
        CharSpan[] charSpans = encoding.getCharTokenSpans();
        long[] specialMask = encoding.getSpecialTokenMask();
        int len = charSpans == null ? 0 : charSpans.length;
        List<TokenSpan> spans = new ArrayList<>(len);
        for (int i = 0; i < len; i++) {
            CharSpan cs = charSpans[i];
            boolean isSpecial = specialMask != null && i < specialMask.length && specialMask[i] != 0L;
            if (cs == null) {
                spans.add(new TokenSpan(-1, -1, true));
            } else {
                spans.add(new TokenSpan(cs.getStart(), cs.getEnd(), isSpecial));
            }
        }
        return spans;
    }

    private static String findMissingAsset(Path modelFile, Path tokenizerFile, Path labelsFile) {
        if (modelFile == null || !Files.isRegularFile(modelFile)) {
            return "ONNX model file not found: " + modelFile;
        }
        if (tokenizerFile == null || !Files.isRegularFile(tokenizerFile)) {
            return "HuggingFace tokenizer file not found: " + tokenizerFile;
        }
        if (labelsFile == null || !Files.isRegularFile(labelsFile)) {
            return "NER labels config file not found: " + labelsFile;
        }
        return null;
    }

    private static InitializedRuntime handleStartupFailure(
            NerModelSpec config,
            String reason,
            Throwable cause
    ) {
        if (config.missingModelBehavior() == MissingModelBehavior.FAIL_FAST) {
            throw new IllegalStateException("[DLP-NER] " + reason, cause);
        }
        log.warn("[DLP-NER] {} — falling back to No-op (missingModelBehavior=FALLBACK_NOOP)", reason);
        return null;
    }

    private static Path toPathOrNull(String pathValue) {
        if (pathValue == null || pathValue.isBlank()) {
            return null;
        }
        return Path.of(pathValue.trim());
    }

    private static void closeQuietly(OrtSession session, HuggingFaceTokenizer tokenizer) {
        if (session != null) {
            try {
                session.close();
            } catch (OrtException ignored) {
                // ignore cleanup failure during initialization rollback
            }
        }
        if (tokenizer != null) {
            tokenizer.close();
        }
    }

    private record InitializedRuntime(
            List<String> idToLabel,
            HuggingFaceTokenizer tokenizer,
            OrtEnvironment environment,
            OrtSession session,
            boolean requiresTokenTypeIds
    ) {
    }
}
