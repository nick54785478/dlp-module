package com.dlp.infrastructure.external.semantic;

import com.dlp.infrastructure.external.semantic.exception.SemanticReviewException;
import com.dlp.infrastructure.external.semantic.model.SemanticReviewConfig;
import com.dlp.infrastructure.external.semantic.model.SemanticReviewVerdict;
import com.dlp.infrastructure.external.semantic.support.SemanticPromptBuilder;
import com.dlp.infrastructure.external.semantic.support.SemanticReviewJsonCodec;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * 本地端 Ollama 語意風險複檢 HTTP 客戶端（External Client 公開入口）。
 * <p>
 * 透過 JDK 21 原生 {@link HttpClient} 呼叫本機或內網 Ollama {@code POST /api/chat}，
 * 並協調 {@link SemanticPromptBuilder} 與 {@link SemanticReviewJsonCodec} 完成請求組裝與結構化回應解析：
 * <ul>
 *   <li><strong>結構化 JSON 契約</strong>：開啟 {@code format: "json"} 與 {@code temperature: 0.0}，
 *       強制小模型僅輸出精簡風險判定 JSON。</li>
 *   <li><strong>防 Prompt Injection 隔離</strong>：委由 {@link SemanticPromptBuilder} 動態產生隨機邊界標籤
 *       包裹待檢內容，阻擋邊界內惡意覆寫指令。</li>
 *   <li><strong>嚴格逾時與字數上限</strong>：強制截斷超長文本並套用毫秒級連線／讀取逾時保護。</li>
 * </ul>
 */
public class OllamaSemanticReviewClient {

    /** 本偵測器識別名稱（寫入去敏稽核明細便於來源歸因） */
    public static final String DETECTOR_NAME = "semantic-ollama";

    private final SemanticReviewConfig config;
    private final HttpClient httpClient;
    private final URI chatEndpoint;

    /**
     * 建立本地 Ollama 語意複檢客戶端。
     *
     * @param config 不可變語意複檢組態
     */
    public OllamaSemanticReviewClient(SemanticReviewConfig config) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        long connectTimeoutMs = Math.min(config.timeoutMs(), 3000L);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .build();
        this.chatEndpoint = URI.create(config.baseUrl() + "/api/chat");
    }

    /**
     * 呼叫本地 Ollama 模型針對待檢文本與去敏前序摘要執行語意風險複檢。
     *
     * @param content              待檢純文字內容
     * @param preliminarySummaries 前序 L1／NER 已去敏摘要清單（僅含分類、分數與偵測器名稱）
     * @return 解析完成之結構化語意判定結果
     * @throws SemanticReviewException 當 HTTP 連線失敗、逾時、非 200 回應或 JSON 解析失敗時拋出
     */
    public SemanticReviewVerdict review(String content, List<String> preliminarySummaries) {
        String truncated = SemanticPromptBuilder.truncate(content, config.maxInputChars());
        String userPrompt = SemanticPromptBuilder.buildIsolatedUserPrompt(truncated, preliminarySummaries);
        String requestBody = SemanticReviewJsonCodec.buildChatRequestBody(
                config.model(),
                SemanticPromptBuilder.systemPrompt(),
                userPrompt,
                config.temperature()
        );

        HttpRequest request = HttpRequest.newBuilder(chatEndpoint)
                .header("Content-Type", "application/json; charset=utf-8")
                .timeout(Duration.ofMillis(config.timeoutMs()))
                .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new SemanticReviewException(
                        "Ollama returned HTTP " + response.statusCode() + " from " + chatEndpoint);
            }
            return SemanticReviewJsonCodec.parseOllamaChatResponse(response.body());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new SemanticReviewException("Ollama semantic review interrupted", ex);
        } catch (IOException ex) {
            throw new SemanticReviewException("Failed to call Ollama at " + chatEndpoint + ": " + ex.getMessage(), ex);
        } catch (IllegalArgumentException ex) {
            throw new SemanticReviewException("Malformed Ollama JSON response: " + ex.getMessage(), ex);
        }
    }

    /**
     * 取得此客戶端使用之不可變組態。
     *
     * @return 語意複檢組態
     */
    public SemanticReviewConfig config() {
        return config;
    }
}
