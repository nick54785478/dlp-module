package com.dlp.application.service;

import com.dlp.application.assembler.InspectionDtoAssembler;
import com.dlp.application.port.in.InspectDocumentUseCase;
import com.dlp.application.port.in.InspectTextUseCase;
import com.dlp.application.port.out.AuditRecorderPort;
import com.dlp.application.port.out.ContentExtractorPort;
import com.dlp.application.port.out.DataMaskerPort;
import com.dlp.application.port.out.DictionaryDetectorPort;
import com.dlp.application.port.out.ExactDataMatcherPort;
import com.dlp.application.port.out.ExternalDataProtectorPort;
import com.dlp.application.port.out.NerDetectorPort;
import com.dlp.application.port.out.PatternDetectorPort;
import com.dlp.application.port.out.PolicyRepositoryPort;
import com.dlp.application.port.out.PolicyRuleRepositoryPort;
import com.dlp.application.port.out.SemanticReviewerPort;
import com.dlp.application.shared.command.InspectDocumentCommand;
import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.dto.DocumentInspectedResult;
import com.dlp.application.shared.dto.ExtractedContentGottenResult;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.dto.PolicyRuleOverrideGottenResult;
import com.dlp.application.shared.dto.ProtectionGottenResult;
import com.dlp.application.shared.dto.TextInspectedResult;
import com.dlp.application.shared.exception.DocumentExtractionException;
import com.dlp.application.shared.exception.DocumentExtractionException.Reason;
import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.InspectionId;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * 機敏資料掃描編排應用服務（CQRS CommandService / Inbound Adapter）。
 * <p>
 * 統一實作 {@link InspectTextUseCase} 與 {@link InspectDocumentUseCase}，比照 {@link PolicyCommandService}
 * 等同聚合寫入服務慣例，於單一應用服務內共享完整分層偵測與處置管線（避免不同 {@code CommandService}
 * 彼此直接注入相依），且僅依賴抽象出站埠（Outbound Ports），不直接耦合任何底層偵測引擎、資料庫 ORM
 * 或外部 KMS 技術細節。
 * <p>
 * <strong>核心編排步驟</strong>：
 * <ol>
 *   <li>解析防護策略（指定策略或系統預設策略），若策略停用則立即短路放行（檔案掃描更可省去解析開銷）。</li>
 *   <li>若為文件掃描，透過 {@link ContentExtractorPort} 依 Magic Bytes 辨識真實 MIME 並安全抽取純文字。</li>
 *   <li>執行 L1 確定性快速偵測（結構化規則校驗、敏感詞典、企業精準名單 EDM）。</li>
 *   <li>若開啟 L2 且 L1 尚未達阻斷門檻，接續執行 L2 本地 AI 辨識（NER／語意複檢）。</li>
 *   <li>依策略之三段風險門檻過濾達標命中項目，彙整最高信心分數並決策處置動作。</li>
 *   <li>執行對應處置（放行、告警、無金鑰遮罩、委派外部 KMS 加密或阻斷）。</li>
 *   <li>針對所有非放行事件寫入不含原始明文的去敏稽核紀錄，並回傳標準掃描結果 DTO。</li>
 * </ol>
 */
@Service
public class InspectionCommandService implements InspectTextUseCase, InspectDocumentUseCase {

    /**
     * 純文字掃描固定標記之標準 MIME 類型
     */
    private static final String TEXT_PLAIN_MIME = "text/plain";

    /**
     * 檔案掃描無法辨識格式或策略停用短路時之預設二進位 MIME 類型
     */
    private static final String FALLBACK_BINARY_MIME = "application/octet-stream";

    /**
     * 需交由 L2 本地 NER 模型辨識之非結構化機敏實體分類集合
     */
    private static final Set<SensitivityType> NER_TYPES = EnumSet.of(
        SensitivityType.PERSON_NAME,
        SensitivityType.ADDRESS,
        SensitivityType.ORGANIZATION
    );

    private final PolicyRepositoryPort policyRepositoryPort;
    private final PolicyRuleRepositoryPort policyRuleRepositoryPort;
    private final ContentExtractorPort contentExtractorPort;
    private final PatternDetectorPort patternDetectorPort;
    private final DictionaryDetectorPort dictionaryDetectorPort;
    private final ExactDataMatcherPort exactDataMatcherPort;
    private final NerDetectorPort nerDetectorPort;
    private final SemanticReviewerPort semanticReviewerPort;
    private final DataMaskerPort dataMaskerPort;
    private final ExternalDataProtectorPort externalDataProtectorPort;
    private final AuditRecorderPort auditRecorderPort;
    private final InspectionDtoAssembler inspectionDtoAssembler;

    /**
     * 建立機敏資料掃描編排服務並注入所有必要的出站埠與資料組裝器。
     *
     * @param policyRepositoryPort      防護策略持久化出站埠
     * @param policyRuleRepositoryPort  策略級規則覆寫持久化出站埠
     * @param contentExtractorPort      檔案內容擷取與真實格式辨識出站埠
     * @param patternDetectorPort       L1 結構化規則與校驗偵測埠
     * @param dictionaryDetectorPort    L1 敏感詞典偵測埠
     * @param exactDataMatcherPort      L1 企業精準名單比對埠
     * @param nerDetectorPort           L2 本地 NER 偵測埠
     * @param semanticReviewerPort      L2 本地語意複檢埠
     * @param dataMaskerPort            無金鑰不可逆遮罩埠
     * @param externalDataProtectorPort 外部 KMS 可逆保護委派埠
     * @param auditRecorderPort         去敏稽核紀錄輸出埠
     * @param inspectionDtoAssembler    掃描結果資料組裝器
     * @throws NullPointerException 當任一必要相依元件為 {@code null} 時拋出
     */
    public InspectionCommandService(
        PolicyRepositoryPort policyRepositoryPort,
        PolicyRuleRepositoryPort policyRuleRepositoryPort,
        ContentExtractorPort contentExtractorPort,
        PatternDetectorPort patternDetectorPort,
        DictionaryDetectorPort dictionaryDetectorPort,
        ExactDataMatcherPort exactDataMatcherPort,
        NerDetectorPort nerDetectorPort,
        SemanticReviewerPort semanticReviewerPort,
        DataMaskerPort dataMaskerPort,
        ExternalDataProtectorPort externalDataProtectorPort,
        AuditRecorderPort auditRecorderPort,
        InspectionDtoAssembler inspectionDtoAssembler
    ) {
        this.policyRepositoryPort = Objects.requireNonNull(policyRepositoryPort, "policyRepositoryPort must not be null");
        this.policyRuleRepositoryPort = Objects.requireNonNull(policyRuleRepositoryPort, "policyRuleRepositoryPort must not be null");
        this.contentExtractorPort = Objects.requireNonNull(contentExtractorPort, "contentExtractorPort must not be null");
        this.patternDetectorPort = Objects.requireNonNull(patternDetectorPort, "patternDetectorPort must not be null");
        this.dictionaryDetectorPort = Objects.requireNonNull(dictionaryDetectorPort, "dictionaryDetectorPort must not be null");
        this.exactDataMatcherPort = Objects.requireNonNull(exactDataMatcherPort, "exactDataMatcherPort must not be null");
        this.nerDetectorPort = Objects.requireNonNull(nerDetectorPort, "nerDetectorPort must not be null");
        this.semanticReviewerPort = Objects.requireNonNull(semanticReviewerPort, "semanticReviewerPort must not be null");
        this.dataMaskerPort = Objects.requireNonNull(dataMaskerPort, "dataMaskerPort must not be null");
        this.externalDataProtectorPort = Objects.requireNonNull(externalDataProtectorPort, "externalDataProtectorPort must not be null");
        this.auditRecorderPort = Objects.requireNonNull(auditRecorderPort, "auditRecorderPort must not be null");
        this.inspectionDtoAssembler = Objects.requireNonNull(inspectionDtoAssembler, "inspectionDtoAssembler must not be null");
    }

    /**
     * 執行純文字機敏資料分層掃描、處置與去敏稽核紀錄。
     *
     * @param command 純文字掃描命令物件，包含待掃描文本、管道、目標策略與追蹤識別碼
     * @return 純文字掃描完成結果 DTO，包含最終處置動作、達標命中明細與處置後文字
     * @throws NullPointerException          當 {@code command} 為 {@code null} 時拋出
     * @throws PolicyNotFoundException       當指定策略不存在或系統無預設啟用策略時拋出
     * @throws UnsupportedOperationException 當策略決策為 {@code DELEGATE_ENCRYPT} 但尚未配置外部 KMS 適配器時拋出
     */
    @Override
    public TextInspectedResult execute(InspectTextCommand command) {
        // 1. 驗證必要命令參數，配發本次掃描識別碼並補齊預設管道與非空文本
        Objects.requireNonNull(command, "command must not be null");

        InspectionId inspectionId = new InspectionId("insp-" + UUID.randomUUID());
        Instant now = Instant.now();
        ContentChannel channel = command.channel() == null ? ContentChannel.TEXT : command.channel();
        String content = command.content() == null ? "" : command.content();

        // 2. 解析目標防護策略並執行共用的分層偵測、處置決策與去敏稽核管線
        PolicyGottenResult policy = resolvePolicy(command.policyId());
        InspectionOutcome outcome = inspectPreparedContent(
            policy,
            channel,
            TEXT_PLAIN_MIME,
            content,
            command.enableL2AiCheck(),
            command.traceId(),
            inspectionId,
            now
        );

        // 3. 透過 Assembler 組裝純文字掃描完成結果 DTO
        return inspectionDtoAssembler.toTextInspectedResult(
            outcome.inspectionId(),
            outcome.action(),
            outcome.highestScore(),
            outcome.findings(),
            outcome.processedContent(),
            outcome.detectedMimeType(),
            outcome.inspectedAt()
        );
    }

    /**
     * 執行文件檔案真實格式辨識、純文字抽取、分層機敏偵測與去敏稽核。
     *
     * @param command 文件掃描命令物件
     * @return 文件檔案掃描完成結果 DTO（包含檔名、真實 {@code detectedMimeType}、處置動作與命中明細）
     * @throws NullPointerException        當 {@code command} 為 {@code null} 時拋出
     * @throws DocumentExtractionException 當檔案為空、超過體積／深度上限或疑似 ZIP Bomb 時拋出
     * @throws PolicyNotFoundException     當指定策略不存在或系統未配置預設啟用策略時拋出
     */
    @Override
    public DocumentInspectedResult execute(InspectDocumentCommand command) {
        // 1. 驗證命令與原始檔案位元組非空，並初始化檢查識別碼與輸入管道
        Objects.requireNonNull(command, "command must not be null");
        if (command.rawContent() == null || command.rawContent().length == 0) {
            throw new DocumentExtractionException(Reason.EMPTY_DOCUMENT, "Uploaded document must not be empty");
        }

        InspectionId inspectionId = new InspectionId("insp-" + UUID.randomUUID());
        Instant now = Instant.now();
        ContentChannel channel = command.channel() == null ? ContentChannel.DOCUMENT : command.channel();

        // 2. 先載入策略；若策略停用則直接短路放行，省去檔案解析與解壓縮開銷
        PolicyGottenResult policy = resolvePolicy(command.policyId());
        InspectionOutcome outcome;
        if (!policy.enabled()) {
            outcome = inspectPreparedContent(
                policy,
                channel,
                FALLBACK_BINARY_MIME,
                "",
                command.enableL2AiCheck(),
                command.traceId(),
                inspectionId,
                now
            );
        } else {
            // 3. 透過 Apache Tika 依 Magic Bytes 辨識真實 MIME 並安全抽取純文字（含大檔與 ZIP Bomb 防護）
            ExtractedContentGottenResult extracted = contentExtractorPort.extract(
                command.rawContent(),
                command.fileName()
            );
            String detectedMime = (extracted.detectedMimeType() == null || extracted.detectedMimeType().isBlank())
                ? FALLBACK_BINARY_MIME
                : extracted.detectedMimeType();

            // 4. 針對抽取後之純文字執行分層偵測、四段門檻決策與去敏稽核落盤
            outcome = inspectPreparedContent(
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

        // 5. 透過 Assembler 組裝含原始檔名與真實 MIME 之文件掃描完成結果 DTO
        return inspectionDtoAssembler.toDocumentInspectedResult(
            outcome.inspectionId(),
            command.fileName(),
            outcome.detectedMimeType(),
            outcome.action(),
            outcome.highestScore(),
            outcome.findings(),
            outcome.processedContent(),
            outcome.inspectedAt()
        );
    }

    /**
     * 解析目標防護策略：優先依指定之 {@code policyId} 查詢；若為 {@code null}，則回退讀取系統預設啟用策略。
     *
     * @param policyId 目標策略識別碼（可為 {@code null}）
     * @return 解析後之防護策略 DTO
     * @throws PolicyNotFoundException 當指定策略不存在或系統未配置預設啟用策略時拋出
     */
    private PolicyGottenResult resolvePolicy(PolicyId policyId) {
        // 若呼叫端明確指定策略識別碼，則嚴格檢索該策略（查無時直接回傳 404 對應例外）
        if (policyId != null) {
            return policyRepositoryPort.findById(policyId)
                .orElseThrow(() -> new PolicyNotFoundException(
                    "DLP policy not found: " + policyId.value()));
        }
        // 未指定策略時回退載入系統預設啟用策略
        return policyRepositoryPort.findDefaultPolicy()
            .orElseThrow(() -> new PolicyNotFoundException("No default enabled DLP policy configured"));
    }

    /**
     * 針對已完成文字準備之內容執行分層偵測、四段門檻決策、處置與去敏稽核落盤（純文字與文件掃描共用）。
     *
     * @param policy           已解析之防護策略
     * @param channel          輸入管道（TEXT / DOCUMENT / API_PAYLOAD 等）
     * @param detectedMimeType 實際偵測之內容 MIME 類型
     * @param content          待掃描純文字內容
     * @param enableL2AiCheck  是否允許啟用 L2 本地 AI 進階辨識
     * @param traceId          外部追蹤識別碼
     * @param inspectionId     本次檢查識別碼
     * @param now              掃描時間戳記
     * @return 內部彙整之掃描執行結果（供純文字／文件入口各自組裝為專屬寫入結果 DTO）
     */
    private InspectionOutcome inspectPreparedContent(
        PolicyGottenResult policy,
        ContentChannel channel,
        String detectedMimeType,
        String content,
        boolean enableL2AiCheck,
        String traceId,
        InspectionId inspectionId,
        Instant now
    ) {
        // 1. 策略停用或待檢內容為空時短路直接放行，不觸發任何偵測器與稽核落盤
        String safeContent = content == null ? "" : content;
        if (!policy.enabled() || safeContent.isEmpty()) {
            return new InspectionOutcome(
                inspectionId,
                DispositionAction.ALLOW,
                0.0,
                List.of(),
                safeContent,
                detectedMimeType,
                now
            );
        }

        // 2. 執行分層偵測管線（L1 確定性偵測 -> 視條件進入 L2 本地 AI 辨識）
        List<DetectionFindingGottenResult> allFindings = runLayeredDetection(safeContent, policy, enableL2AiCheck);
        RiskThreshold threshold = policy.riskThreshold();

        // 3. 過濾未達告警門檻之低風險候選項目，並依文本出現位置升冪、信心分數降冪排序
        List<DetectionFindingGottenResult> actionableFindings = allFindings.stream()
            .filter(finding -> finding.score().value() >= threshold.auditThreshold())
            .sorted(Comparator.comparingInt((DetectionFindingGottenResult f) -> f.span().startIndex())
                .thenComparing(Comparator.comparingDouble((DetectionFindingGottenResult f) -> f.score().value()).reversed()))
            .toList();

        double highestScore = actionableFindings.stream()
            .mapToDouble(f -> f.score().value())
            .max()
            .orElse(0.0);

        // 4. 依據最高風險分數決定最終處置動作，並產出對應之處置後文字內容
        DispositionAction action = decideDisposition(policy, highestScore);
        String processedContent = applyDisposition(action, safeContent, actionableFindings, policy, traceId);

        // 5. 針對所有非放行事件寫入去敏稽核紀錄（放行事件不落盤，避免製造稽核噪音）
        if (action != DispositionAction.ALLOW) {
            auditRecorderPort.record(inspectionDtoAssembler.toAuditCommand(
                inspectionId,
                traceId,
                policy.policyId(),
                channel,
                detectedMimeType,
                action,
                highestScore,
                actionableFindings,
                now
            ));
        }

        return new InspectionOutcome(
            inspectionId,
            action,
            highestScore,
            actionableFindings,
            processedContent,
            detectedMimeType,
            now
        );
    }

    /**
     * 純文字與文件掃描管線共用之內部彙整結果載體（僅於服務內部傳遞，不對外暴露）。
     *
     * @param inspectionId     本次檢查唯一識別碼
     * @param action           最終決策之處置動作
     * @param highestScore     達標命中項目之最高信心分數
     * @param findings         達告警門檻之去敏命中明細清單
     * @param processedContent 處置後文字內容（{@code BLOCK} 時為 {@code null}）
     * @param detectedMimeType 實際偵測之 MIME 類型
     * @param inspectedAt      掃描完成時間（UTC）
     */
    private record InspectionOutcome(
        InspectionId inspectionId,
        DispositionAction action,
        double highestScore,
        List<DetectionFindingGottenResult> findings,
        String processedContent,
        String detectedMimeType,
        Instant inspectedAt
    ) {
    }

    /**
     * 執行分層偵測管線（L1 快速偵測 + 條件式 L2 本地 AI 辨識）。
     * <p>
     * L1 階段必定依策略啟用項目執行結構化規則、敏感詞典與精準名單比對；
     * L2 階段具備效能短路機制：僅在呼叫端明確啟用 {@code enableL2AiCheck} 且 L1 結果
     * 尚未達到阻斷門檻時，才進一步呼叫耗時較高之本地 NER 與語意複檢埠。
     *
     * @param content         待掃描純文字內容
     * @param policy          本次套用之防護策略
     * @param enableL2AiCheck 是否允許啟用 L2 本地 AI 進階辨識
     * @return 彙整各偵測層產出之原始命中清單（尚未過濾告警門檻）
     */
    private List<DetectionFindingGottenResult> runLayeredDetection(
        String content,
        PolicyGottenResult policy,
        boolean enableL2AiCheck
    ) {
        Set<SensitivityType> enabledTypes = policy.enabledTypes();

        // L1：毫秒級確定性偵測（RE2/J 規則校驗含策略級覆寫、Aho-Corasick 敏感詞典、Guava EDM 精準名單）
        Map<SensitivityType, PolicyRuleOverrideGottenResult> policyOverrides = loadPolicyOverrides(policy.policyId());
        List<DetectionFindingGottenResult> findings = new ArrayList<>(
            safeList(patternDetectorPort.detect(content, enabledTypes, policyOverrides)));
        if (enabledTypes.contains(SensitivityType.CUSTOM_KEYWORD)) {
            findings.addAll(safeList(dictionaryDetectorPort.detect(content)));
        }
        if (enabledTypes.contains(SensitivityType.EXACT_DATA_MATCH)) {
            findings.addAll(safeList(exactDataMatcherPort.detect(content)));
        }

        double preliminaryMax = findings.stream()
            .mapToDouble(f -> f.score().value())
            .max()
            .orElse(0.0);

        // L2：若 L1 已達阻斷門檻則直接短路略過 AI 推論，以降低整體延遲與資源耗用
        if (enableL2AiCheck && preliminaryMax < policy.riskThreshold().blockThreshold()) {
            Set<SensitivityType> enabledNerTypes = EnumSet.noneOf(SensitivityType.class);
            for (SensitivityType nerType : NER_TYPES) {
                if (enabledTypes.contains(nerType)) {
                    enabledNerTypes.add(nerType);
                }
            }
            if (!enabledNerTypes.isEmpty()) {
                findings.addAll(safeList(nerDetectorPort.detect(content, enabledNerTypes)));
            }
            if (enabledTypes.contains(SensitivityType.SEMANTIC_CONFIDENTIAL)) {
                // 將前序命中明細一併提供給語意模型作為風險判斷上下文
                findings.addAll(safeList(semanticReviewerPort.review(content, List.copyOf(findings))));
            }
        }
        return findings;
    }

    /**
     * 依據最高信心分數與策略三段風險門檻決策最終處置動作。
     * <p>
     * 判定區間如下：
     * <ul>
     *   <li>{@code score < auditThreshold} → {@link DispositionAction#ALLOW}</li>
     *   <li>{@code auditThreshold <= score < maskThreshold} → {@link DispositionAction#AUDIT}</li>
     *   <li>{@code maskThreshold <= score < blockThreshold} → 依策略預設動作回傳
     *       {@link DispositionAction#DELEGATE_ENCRYPT} 或 {@link DispositionAction#MASK}</li>
     *   <li>{@code score >= blockThreshold} → {@link DispositionAction#BLOCK}</li>
     * </ul>
     *
     * @param policy       本次套用之防護策略
     * @param highestScore 達標命中項目中之最高信心分數
     * @return 最終決策之處置動作
     */
    private DispositionAction decideDisposition(PolicyGottenResult policy, double highestScore) {
        RiskThreshold threshold = policy.riskThreshold();
        if (highestScore < threshold.auditThreshold()) {
            return DispositionAction.ALLOW;
        }
        if (highestScore >= threshold.blockThreshold()) {
            return DispositionAction.BLOCK;
        }
        if (highestScore >= threshold.maskThreshold()) {
            return policy.defaultAction() == DispositionAction.DELEGATE_ENCRYPT
                ? DispositionAction.DELEGATE_ENCRYPT
                : DispositionAction.MASK;
        }
        return DispositionAction.AUDIT;
    }

    /**
     * 依據決策後之處置動作對原文執行轉換或攔截。
     * <p>
     * 嚴守 DLP 與 KMS 職責邊界：{@code MASK} 由本地無金鑰遮罩埠處理；
     * {@code DELEGATE_ENCRYPT} 委派外部 KMS／加密服務處理；{@code BLOCK} 回傳 {@code null}
     * 以確保高風險明文不被放行至下游。
     *
     * @param action   最終處置動作
     * @param content  原始待掃描文字內容
     * @param findings 達告警門檻之命中明細清單
     * @param policy   本次套用之防護策略
     * @param traceId  外部追蹤識別碼（委派 KMS 存取稽核關聯用）
     * @return 處置後之文字內容；當處置動作為 {@link DispositionAction#BLOCK} 時回傳 {@code null}
     */
    private String applyDisposition(
        DispositionAction action,
        String content,
        List<DetectionFindingGottenResult> findings,
        PolicyGottenResult policy,
        String traceId
    ) {
        return switch (action) {
            case ALLOW, AUDIT -> content;
            case MASK -> dataMaskerPort.mask(content, findings, policy.maskingMode());
            case DELEGATE_ENCRYPT -> {
                ProtectionGottenResult result = externalDataProtectorPort.protect(content, findings, traceId);
                yield result.protectedContent();
            }
            case BLOCK -> null;
        };
    }

    /**
     * 依策略識別碼載入該策略專屬之 L1 規則覆寫映射表（查無覆寫時回傳空 Map，自動沿用全域預設）。
     *
     * @param policyId 目標防護策略識別碼
     * @return 機敏大類對應之策略覆寫映射表
     */
    private Map<SensitivityType, PolicyRuleOverrideGottenResult> loadPolicyOverrides(PolicyId policyId) {
        List<PolicyRuleOverrideGottenResult> rules = policyRuleRepositoryPort.findByPolicyId(policyId);
        if (rules == null || rules.isEmpty()) {
            return Map.of();
        }
        Map<SensitivityType, PolicyRuleOverrideGottenResult> overrideMap = new EnumMap<>(SensitivityType.class);
        for (PolicyRuleOverrideGottenResult rule : rules) {
            if (rule != null && rule.sensitivityType() != null) {
                overrideMap.put(rule.sensitivityType(), rule);
            }
        }
        return overrideMap;
    }

    /**
     * 防禦性空集合轉換工具，避免外部適配器回傳 {@code null} 導致後續聚合發生空指標例外。
     *
     * @param list 偵測器回傳之命中清單（可能為 {@code null}）
     * @return 非 {@code null} 之命中清單
     */
    private static List<DetectionFindingGottenResult> safeList(List<DetectionFindingGottenResult> list) {
        return list == null ? List.of() : list;
    }
}
