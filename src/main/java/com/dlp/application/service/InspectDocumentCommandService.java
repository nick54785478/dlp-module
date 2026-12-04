package com.dlp.application.service;

import com.dlp.application.port.in.InspectDocumentUseCase;
import com.dlp.application.port.out.ContentExtractorPort;
import com.dlp.application.shared.command.InspectDocumentCommand;
import com.dlp.application.shared.dto.ExtractedContentGottenResult;
import com.dlp.application.shared.dto.InspectionGottenResult;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.exception.DocumentExtractionException;
import com.dlp.application.shared.exception.DocumentExtractionException.Reason;
import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.InspectionId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * 文件檔案機敏資料掃描編排應用服務（CQRS CommandService / Inbound Adapter）。
 * <p>
 * 實作 {@link InspectDocumentUseCase}，專責編排檔案掃描完整流程：
 * <ol>
 *   <li>驗證檔案位元組非空並解析目標防護策略；若策略已停用則立即短路放行，避免無謂之檔案解析開銷。</li>
 *   <li>透過 {@link ContentExtractorPort} 依 Magic Bytes 辨識真實 MIME 類型、套用安全上限並抽取純文字。</li>
 *   <li>複用 {@link InspectTextCommandService} 之分層偵測、四段門檻決策、無金鑰遮罩與零明文稽核管線，
 *       並於稽核與結果中保留真實偵測之 MIME 類型。</li>
 * </ol>
 */
@Service
public class InspectDocumentCommandService implements InspectDocumentUseCase {

    private static final String FALLBACK_BINARY_MIME = "application/octet-stream";

    private final ContentExtractorPort contentExtractorPort;
    private final InspectTextCommandService inspectTextCommandService;

    /**
     * 建立文件檔案掃描編排服務。
     *
     * @param contentExtractorPort      檔案內容擷取與真實格式辨識出站埠
     * @param inspectTextCommandService 共用分層偵測、處置與稽核編排服務
     */
    public InspectDocumentCommandService(
            ContentExtractorPort contentExtractorPort,
            InspectTextCommandService inspectTextCommandService
    ) {
        this.contentExtractorPort = Objects.requireNonNull(
                contentExtractorPort, "contentExtractorPort must not be null");
        this.inspectTextCommandService = Objects.requireNonNull(
                inspectTextCommandService, "inspectTextCommandService must not be null");
    }

    /**
     * 執行文件檔案真實格式辨識、純文字抽取、分層機敏偵測與去敏稽核。
     *
     * @param command 文件掃描命令物件
     * @return 掃描檢查執行結果 DTO（包含真實 {@code detectedMimeType}、處置動作與命中明細）
     * @throws NullPointerException        當 {@code command} 為 {@code null} 時拋出
     * @throws DocumentExtractionException 當檔案為空、超過體積／深度上限或疑似 ZIP Bomb 時拋出
     * @throws PolicyNotFoundException     當指定策略不存在或系統未配置預設啟用策略時拋出
     */
    @Override
    public InspectionGottenResult execute(InspectDocumentCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        if (command.rawContent() == null || command.rawContent().length == 0) {
            throw new DocumentExtractionException(Reason.EMPTY_DOCUMENT, "Uploaded document must not be empty");
        }

        InspectionId inspectionId = new InspectionId("insp-" + UUID.randomUUID());
        Instant now = Instant.now();
        ContentChannel channel = command.channel() == null ? ContentChannel.DOCUMENT : command.channel();

        // 先載入策略；若策略停用則直接短路放行，省去檔案解析與解壓縮開銷
        PolicyGottenResult policy = inspectTextCommandService.resolvePolicy(command.policyId());
        if (!policy.enabled()) {
            return inspectTextCommandService.inspectPreparedContent(
                    policy,
                    channel,
                    FALLBACK_BINARY_MIME,
                    "",
                    command.enableL2AiCheck(),
                    command.traceId(),
                    inspectionId,
                    now
            );
        }

        // 依 Magic Bytes 辨識真實格式並抽取純文字（內含大檔與 ZIP Bomb 防護）
        ExtractedContentGottenResult extracted = contentExtractorPort.extract(
                command.rawContent(),
                command.fileName()
        );
        String detectedMime = (extracted.detectedMimeType() == null || extracted.detectedMimeType().isBlank())
                ? FALLBACK_BINARY_MIME
                : extracted.detectedMimeType();

        return inspectTextCommandService.inspectPreparedContent(
                policy,
                channel,
                detectedMime,
                extracted.extractedText(),
                command.enableL2AiCheck(),
                command.traceId(),
                inspectionId,
                now
        );
    }
}
