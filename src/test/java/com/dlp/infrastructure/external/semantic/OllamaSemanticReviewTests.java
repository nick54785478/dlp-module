package com.dlp.infrastructure.external.semantic;

import static org.assertj.core.api.Assertions.assertThat;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.adapter.SemanticReviewerAdapter;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.dlp.infrastructure.external.semantic.model.SemanticReviewConfig;
import com.dlp.infrastructure.external.semantic.model.SemanticReviewConfig.FailureStrategy;
import com.dlp.infrastructure.external.semantic.support.SemanticReviewJsonCodec;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@link OllamaSemanticReviewClient}、{@link SemanticReviewJsonCodec} 與
 * {@link SemanticReviewerAdapter} BDD 整合測試（P4-15）。
 * <p>
 * 透過 JDK 內建 {@link HttpServer} 模擬本地 Ollama {@code /api/chat}，於無需真實大型模型下完整驗證：
 * 防 Prompt Injection 邊界隔離、結構化 JSON／Markdown 圍欄容錯解析、精準與回退區間定位、
 * 零明文證據遮罩，以及逾時／異常時之 {@code DEGRADE_SKIP} 與 {@code FAIL_CLOSED_BLOCK} 策略。
 */
class OllamaSemanticReviewTests {

    private HttpServer mockServer;
    private String baseUrl;
    private final AtomicReference<String> lastRequestBody = new AtomicReference<>();
    private final AtomicReference<MockResponse> nextResponse = new AtomicReference<>();

    private record MockResponse(int statusCode, String body, long delayMs) {
    }

    @BeforeEach
    void setUp() throws IOException {
        mockServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockServer.createContext("/api/chat", exchange -> {
            byte[] reqBytes = exchange.getRequestBody().readAllBytes();
            lastRequestBody.set(new String(reqBytes, StandardCharsets.UTF_8));

            MockResponse mock = nextResponse.get();
            if (mock.delayMs() > 0) {
                try {
                    Thread.sleep(mock.delayMs());
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] respBytes = mock.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(mock.statusCode(), respBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(respBytes);
            }
        });
        mockServer.start();
        baseUrl = "http://127.0.0.1:" + mockServer.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (mockServer != null) {
            mockServer.stop(0);
        }
    }

    /**
     * Feature: 本地 Ollama 語意複檢命中商業合約機密與零明文證據保護
     * Scenario: 文本包含商業授權合約條款時，Ollama 應收到防注入邊界請求並回傳精準區間與零明文 maskedSnippet
     *   Given 本機模擬 Ollama 伺服器回傳 sensitive=true、confidence=0.91、category=CONTRACT 與摘錄片段
     *   When 呼叫 SemanticReviewerAdapter.review 並帶入一筆前序去敏命中摘要
     *   Then 請求包含 format=json、stream=false 與隨機邊界標籤，回應命中 SEMANTIC_CONFIDENTIAL 且 maskedSnippet 不含原文
     */
    @Test
    void shouldDetectConfidentialContractAndMaskEvidenceWithoutPlaintext() {
        String ollamaBody = """
                {
                  "model": "qwen2.5:3b",
                  "done": true,
                  "message": {
                    "role": "assistant",
                    "content": "{\\"sensitive\\": true, \\"confidence\\": 0.91, \\"category\\": \\"CONTRACT\\", \\"excerpt\\": \\"授權金新台幣五千萬元整\\", \\"reason\\": \\"Contains confidential licensing fee\\"}"
                  }
                }
                """;
        nextResponse.set(new MockResponse(200, ollamaBody, 0));

        SemanticReviewerAdapter adapter = createAdapter(5000L, 0.75, FailureStrategy.DEGRADE_SKIP);
        String content = "甲方同意支付乙方技術移轉授權金新台幣五千萬元整並遵守保密條款。";
        List<DetectionFindingGottenResult> preliminary = List.of(new DetectionFindingGottenResult(
                SensitivityType.ORGANIZATION,
                new TextSpan(0, 2),
                new ConfidenceScore(0.80),
                "ner-onnx",
                "ORGANIZATION:**"
        ));

        List<DetectionFindingGottenResult> findings = adapter.review(content, preliminary);

        // 驗證送往 Ollama 之請求格式與防 Prompt Injection 邊界
        String sentJson = lastRequestBody.get();
        assertThat(sentJson).contains("\"format\":\"json\"");
        assertThat(sentJson).contains("\"stream\":false");
        assertThat(sentJson).contains("<DLP_INSPECT_DATA_");
        assertThat(sentJson).contains("ORGANIZATION (score=0.8, detector=ner-onnx)");

        // 驗證回傳命中區間與零明文證據
        assertThat(findings).hasSize(1);
        DetectionFindingGottenResult finding = findings.get(0);
        assertThat(finding.sensitivityType()).isEqualTo(SensitivityType.SEMANTIC_CONFIDENTIAL);
        assertThat(finding.score().value()).isEqualTo(0.91);
        assertThat(finding.detectorName()).isEqualTo(OllamaSemanticReviewClient.DETECTOR_NAME);
        assertThat(content.substring(finding.span().startIndex(), finding.span().endIndex()))
                .isEqualTo("授權金新台幣五千萬元整");
        assertThat(finding.maskedSnippet())
                .startsWith("SEMANTIC_CONFIDENTIAL:[CONTRACT] ")
                .doesNotContain("授權金新台幣五千萬元整");
    }

    /**
     * Feature: 語意複檢容錯解析（Markdown 圍欄、Unicode 跳脫與低於門檻／非敏感放行）
     * Scenario: 當模型回傳非敏感或低信心分數應放行；回傳 Markdown 圍欄與改寫摘錄時應安全解析並退回摘要區間
     *   Given 模擬 Ollama 分別回傳低信心敏感判定與包裹於 Markdown 圍欄的高信心原始碼判定
     *   When 呼叫 SemanticReviewerAdapter.review
     *   Then 低於 minConfidence 者回傳空清單；高信心改寫摘錄則正確命中並使用安全摘要區間
     */
    @Test
    void shouldFilterLowConfidenceAndParseMarkdownFencedVerdictSafely() {
        SemanticReviewerAdapter adapter = createAdapter(5000L, 0.75, FailureStrategy.DEGRADE_SKIP);

        // 1. 分數低於 minConfidence (0.75) → 不觸發告警
        nextResponse.set(new MockResponse(200, """
                {"message":{"content":"{\\"sensitive\\":true,\\"confidence\\":0.60,\\"category\\":\\"CONTRACT\\",\\"excerpt\\":\\"\\",\\"reason\\":\\"uncertain\\"}"}}
                """, 0));
        assertThat(adapter.review("一般商業往來信件。", List.of())).isEmpty();

        // 2. Markdown 圍欄 + 改寫摘錄（無法於原文 indexOf 定位）→ 退回摘要區間 [0, min(len, 64))
        nextResponse.set(new MockResponse(200, """
                {"message":{"content":"```json\\n{\\"sensitive\\":true,\\"confidence\\":0.88,\\"category\\":\\"SOURCE_CODE\\",\\"excerpt\\":\\"paraphrased snippet\\",\\"reason\\":\\"proprietary code\\"}\\n```"}}
                """, 0));
        String sourceText = "public class SecretPricingAlgorithm { double computeMargin() { return 0.42; } }";
        List<DetectionFindingGottenResult> findings = adapter.review(sourceText, List.of());

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).span().startIndex()).isZero();
        assertThat(findings.get(0).span().endIndex()).isEqualTo(64);
        assertThat(findings.get(0).maskedSnippet())
                .startsWith("SEMANTIC_CONFIDENTIAL:[SOURCE_CODE] ")
                .contains("***(64 chars)***")
                .doesNotContain("SecretPricingAlgorithm")
                .hasSizeLessThan(120);
    }

    /**
     * Feature: Ollama 異常、非法 JSON 與逾時失敗策略（DEGRADE_SKIP vs FAIL_CLOSED_BLOCK）
     * Scenario: 當 Ollama 回傳 HTTP 500、非法 JSON 或逾時時，DEGRADE_SKIP 應安全降級而 FAIL_CLOSED_BLOCK 應阻斷
     *   Given 模擬 Ollama 分別回傳 500 錯誤與超過 timeoutMs 的延遲回應
     *   When 分別以 DEGRADE_SKIP 與 FAIL_CLOSED_BLOCK 呼叫 SemanticReviewerAdapter.review
     *   Then DEGRADE_SKIP 回傳空清單不中斷主線，FAIL_CLOSED_BLOCK 回傳 0.95 高風險阻斷訊號
     */
    @Test
    void shouldApplyDegradeSkipAndFailClosedBlockStrategiesOnErrorsOrTimeout() {
        // 1. HTTP 500 + DEGRADE_SKIP → 安全降級回傳空清單
        nextResponse.set(new MockResponse(500, "internal error", 0));
        SemanticReviewerAdapter degradeAdapter = createAdapter(1000L, 0.75, FailureStrategy.DEGRADE_SKIP);
        assertThat(degradeAdapter.review("機密架構規劃文件", List.of())).isEmpty();

        // 2. 逾時（delay 600ms > timeout 200ms）+ FAIL_CLOSED_BLOCK → 回傳 0.95 阻斷訊號
        nextResponse.set(new MockResponse(200, "{\"message\":{\"content\":\"{}\"}}", 600));
        SemanticReviewerAdapter failClosedAdapter = createAdapter(200L, 0.75, FailureStrategy.FAIL_CLOSED_BLOCK);
        List<DetectionFindingGottenResult> blockedFindings = failClosedAdapter.review("機密架構規劃文件", List.of());

        assertThat(blockedFindings).hasSize(1);
        assertThat(blockedFindings.get(0).sensitivityType()).isEqualTo(SensitivityType.SEMANTIC_CONFIDENTIAL);
        assertThat(blockedFindings.get(0).score().value()).isEqualTo(0.95);
        assertThat(blockedFindings.get(0).maskedSnippet()).isEqualTo("SEMANTIC_CONFIDENTIAL:[L2_UNAVAILABLE]");
    }

    private SemanticReviewerAdapter createAdapter(long timeoutMs, double minConfidence, FailureStrategy strategy) {
        SemanticReviewConfig config = new SemanticReviewConfig(
                true,
                baseUrl,
                "qwen2.5:3b",
                timeoutMs,
                4000,
                minConfidence,
                0.0,
                strategy
        );
        return new SemanticReviewerAdapter(new OllamaSemanticReviewClient(config), new DataMaskingEngine());
    }
}
