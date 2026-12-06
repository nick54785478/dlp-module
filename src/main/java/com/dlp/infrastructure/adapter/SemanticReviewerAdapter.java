package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.SemanticReviewerPort;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.dlp.infrastructure.external.semantic.OllamaSemanticReviewClient;
import com.dlp.infrastructure.external.semantic.exception.SemanticReviewException;
import com.dlp.infrastructure.external.semantic.model.SemanticReviewConfig;
import com.dlp.infrastructure.external.semantic.model.SemanticReviewConfig.FailureStrategy;
import com.dlp.infrastructure.external.semantic.model.SemanticReviewVerdict;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * L2 本地端語意風險複檢出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link SemanticReviewerPort}，協調 {@link OllamaSemanticReviewClient} 與 {@link DataMaskingEngine}：
 * <ul>
 *   <li>僅傳遞去敏前序摘要給 Ollama，不洩漏額外明文。</li>
 *   <li>將模型判定結果轉換為 {@link SensitivityType#SEMANTIC_CONFIDENTIAL} 命中明細，
 *       並強制透過 {@link DataMaskingEngine} 產出零明文 {@code maskedSnippet}。</li>
 *   <li>連線失敗、逾時或回應非法 JSON 時依 {@link FailureStrategy} 執行 {@code DEGRADE_SKIP}（預設安全降級）
 *       或 {@code FAIL_CLOSED_BLOCK}（高安全閘道阻斷）。</li>
 * </ul>
 * <p>
 * 本類別由 {@code DlpL2AiConfig} 依據 {@code dlp.ai.enabled=true} 且 {@code dlp.semantic.enabled=true}
 * 條件式註冊；任一開關關閉時由 {@code DlpOptionalPortConfig} 提供零成本 No-op 適配器。
 */
public class SemanticReviewerAdapter implements SemanticReviewerPort {

    private static final Logger log = LoggerFactory.getLogger(SemanticReviewerAdapter.class);
    private static final int FALLBACK_EXCERPT_SPAN_LENGTH = 64;
    private static final int COMPACT_MASK_THRESHOLD = 12;
    private static final int COMPACT_KEEP_EDGE_CHARS = 3;
    private static final double FAIL_CLOSED_BLOCK_SCORE = 0.95;

    private final OllamaSemanticReviewClient reviewClient;
    private final DataMaskingEngine dataMaskingEngine;

    /**
     * 建立 L2 本地語意風險複檢出站適配器。
     *
     * @param reviewClient      本地 Ollama HTTP 語意複檢客戶端
     * @param dataMaskingEngine 無金鑰不可逆遮罩引擎（用於產出零明文證據片段）
     */
    public SemanticReviewerAdapter(
            OllamaSemanticReviewClient reviewClient,
            DataMaskingEngine dataMaskingEngine
    ) {
        this.reviewClient = Objects.requireNonNull(reviewClient, "reviewClient must not be null");
        this.dataMaskingEngine = Objects.requireNonNull(dataMaskingEngine, "dataMaskingEngine must not be null");
    }

    /**
     * 執行本地 Ollama 語意風險複檢並組裝零明文命中結果。
     *
     * @param content             待複檢純文字內容
     * @param preliminaryFindings 前序偵測層（L1 + NER）已產出之初步命中明細
     * @return 語意複檢判定之去敏命中結果清單
     */
    @Override
    public List<DetectionFindingGottenResult> review(
            String content,
            List<DetectionFindingGottenResult> preliminaryFindings
    ) {
        SemanticReviewConfig config = reviewClient.config();
        if (!config.enabled() || content == null || content.isBlank()) {
            return List.of();
        }
        List<String> deidentifiedSummaries = toDeidentifiedSummaries(preliminaryFindings);
        long startNanos = System.nanoTime();
        try {
            SemanticReviewVerdict verdict = reviewClient.review(content, deidentifiedSummaries);
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            log.info(
                    "[DLP-SEMANTIC] Review completed: sensitive={}, confidence={}, category={}, minConfidence={}, elapsedMs={}",
                    verdict.sensitive(),
                    verdict.confidence(),
                    verdict.category(),
                    config.minConfidence(),
                    elapsedMs
            );
            if (!verdict.sensitive() || verdict.confidence() < config.minConfidence()) {
                return List.of();
            }
            return List.of(toFinding(content, verdict));
        } catch (SemanticReviewException ex) {
            return handleFailure(content, config, ex);
        }
    }

    private DetectionFindingGottenResult toFinding(String content, SemanticReviewVerdict verdict) {
        TextSpan span = locateExcerptSpan(content, verdict.excerpt());
        String matchedText = content.substring(span.startIndex(), span.endIndex());
        String maskedSegment = formatCompactMaskedSegment(matchedText);
        String maskedSnippet = SensitivityType.SEMANTIC_CONFIDENTIAL.name()
                + ":[" + verdict.category().name() + "] " + maskedSegment;
        double roundedScore = Math.min(1.0, Math.round(verdict.confidence() * 1000.0) / 1000.0);
        return new DetectionFindingGottenResult(
                SensitivityType.SEMANTIC_CONFIDENTIAL,
                span,
                new ConfidenceScore(roundedScore),
                OllamaSemanticReviewClient.DETECTOR_NAME,
                maskedSnippet
        );
    }

    /**
     * 針對語意複檢命中的長句／整段條款產出精簡且零明文的遮罩預覽片段，避免產生過長連續星號
     * 或超出 {@code dlp_inspection_finding.masked_snippet}（500 字元）欄位上限。
     *
     * @param matchedText 命中的原始文字片段
     * @return 精簡且不含中間明文之遮罩字串
     */
    private String formatCompactMaskedSegment(String matchedText) {
        if (matchedText.length() <= COMPACT_MASK_THRESHOLD) {
            return dataMaskingEngine.maskSegment(matchedText, MaskingMode.PARTIAL_MASK);
        }
        String head = matchedText.substring(0, COMPACT_KEEP_EDGE_CHARS);
        String tail = matchedText.substring(matchedText.length() - COMPACT_KEEP_EDGE_CHARS);
        return head + "***(" + matchedText.length() + " chars)***" + tail;
    }

    private List<DetectionFindingGottenResult> handleFailure(
            String content,
            SemanticReviewConfig config,
            SemanticReviewException ex
    ) {
        if (config.failureStrategy() == FailureStrategy.FAIL_CLOSED_BLOCK) {
            log.warn("[DLP-SEMANTIC] Semantic review unavailable ({}); enforcing FAIL_CLOSED_BLOCK", ex.getMessage());
            int endIdx = Math.min(content.length(), 1);
            return List.of(new DetectionFindingGottenResult(
                    SensitivityType.SEMANTIC_CONFIDENTIAL,
                    new TextSpan(0, endIdx),
                    new ConfidenceScore(FAIL_CLOSED_BLOCK_SCORE),
                    OllamaSemanticReviewClient.DETECTOR_NAME,
                    SensitivityType.SEMANTIC_CONFIDENTIAL.name() + ":[L2_UNAVAILABLE]"
            ));
        }
        log.warn("[DLP-SEMANTIC] Semantic review unavailable ({}); degrading gracefully (DEGRADE_SKIP)", ex.getMessage());
        return List.of();
    }

    private static TextSpan locateExcerptSpan(String content, String excerpt) {
        if (excerpt != null && !excerpt.isBlank()) {
            int idx = content.indexOf(excerpt);
            if (idx >= 0) {
                return new TextSpan(idx, idx + excerpt.length());
            }
        }
        return new TextSpan(0, Math.min(content.length(), FALLBACK_EXCERPT_SPAN_LENGTH));
    }

    private static List<String> toDeidentifiedSummaries(List<DetectionFindingGottenResult> findings) {
        if (findings == null || findings.isEmpty()) {
            return List.of();
        }
        return findings.stream()
                .filter(Objects::nonNull)
                .map(f -> f.sensitivityType().name()
                        + " (score=" + f.score().value()
                        + ", detector=" + f.detectorName() + ")")
                .toList();
    }
}
