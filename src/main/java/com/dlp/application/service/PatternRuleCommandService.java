package com.dlp.application.service;

import com.dlp.application.assembler.PatternRuleDtoAssembler;
import com.dlp.application.port.in.CreatePatternRuleUseCase;
import com.dlp.application.port.in.UpdatePatternRuleUseCase;
import com.dlp.application.port.out.PatternRuleReloaderPort;
import com.dlp.application.port.out.PatternRuleRepositoryPort;
import com.dlp.application.shared.command.CreatePatternRuleCommand;
import com.dlp.application.shared.command.SavePatternRuleCommand;
import com.dlp.application.shared.command.UpdatePatternRuleCommand;
import com.dlp.application.shared.dto.PatternRuleCreatedResult;
import com.dlp.application.shared.dto.PatternRuleGottenResult;
import com.dlp.application.shared.dto.PatternRuleUpdatedResult;
import com.dlp.application.shared.exception.DuplicatePatternRuleCodeException;
import com.dlp.application.shared.exception.PatternRuleNotFoundException;
import com.dlp.application.shared.vo.RuleId;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * L1 正則偵測規則寫入端應用服務（CQRS CommandService）。
 * <p>
 * 實作 {@link CreatePatternRuleUseCase} 與 {@link UpdatePatternRuleUseCase}：
 * <ol>
 *   <li>寫入前驗證欄位完整性、三段分數範圍、Google RE2/J 正則語法、開放式驗證器代碼存在性與
 *       {@code validatorConfig} 規格合法性。</li>
 *   <li>透過 {@link PatternRuleRepositoryPort} 完成持久化。</li>
 *   <li>異動完成後即時呼叫 {@link PatternRuleReloaderPort#reload(List)} 原子熱切換線上掃描快照。</li>
 * </ol>
 */
@Service
@Transactional
public class PatternRuleCommandService implements CreatePatternRuleUseCase, UpdatePatternRuleUseCase {

    private final PatternRuleRepositoryPort patternRuleRepositoryPort;
    private final PatternRuleReloaderPort patternRuleReloaderPort;
    private final PatternRuleDtoAssembler patternRuleDtoAssembler;

    /**
     * 建立正則偵測規則寫入端服務。
     *
     * @param patternRuleRepositoryPort 正則規則持久化出站埠
     * @param patternRuleReloaderPort   正則引擎預檢與熱重載出站埠
     * @param patternRuleDtoAssembler   正則規則應用層資料組裝器
     */
    public PatternRuleCommandService(
            PatternRuleRepositoryPort patternRuleRepositoryPort,
            PatternRuleReloaderPort patternRuleReloaderPort,
            PatternRuleDtoAssembler patternRuleDtoAssembler
    ) {
        this.patternRuleRepositoryPort = Objects.requireNonNull(
                patternRuleRepositoryPort, "patternRuleRepositoryPort must not be null");
        this.patternRuleReloaderPort = Objects.requireNonNull(
                patternRuleReloaderPort, "patternRuleReloaderPort must not be null");
        this.patternRuleDtoAssembler = Objects.requireNonNull(
                patternRuleDtoAssembler, "patternRuleDtoAssembler must not be null");
    }

    /**
     * 建立新的自訂 L1 正則偵測規則並即時觸發引擎熱重載。
     *
     * @param command 建立正則規則命令物件
     * @return 建立完成之正則規則結果 DTO
     * @throws NullPointerException              當必要命令物件或 {@code sensitivityType} 為 {@code null} 時拋出
     * @throws IllegalArgumentException          當參數、RE2/J 語法、驗證器代碼或動態設定不合法時拋出
     * @throws DuplicatePatternRuleCodeException 當業務規則代碼已存在時拋出
     */
    @Override
    public PatternRuleCreatedResult execute(CreatePatternRuleCommand command) {
        // 1. 驗證並正規化規則代碼、區域、分類、驗證器代碼與參數設定（統一轉大寫避免大小寫重複）
        Objects.requireNonNull(command, "command must not be null");
        String normalizedCode = requireNonBlank(command.ruleCode(), "ruleCode").toUpperCase(Locale.ROOT);
        String normalizedRegion = requireNonBlank(command.region(), "region").toUpperCase(Locale.ROOT);
        String normalizedCategory = requireNonBlank(command.category(), "category").toUpperCase(Locale.ROOT);
        Objects.requireNonNull(command.sensitivityType(), "sensitivityType must not be null");
        String regexPattern = requireNonBlank(command.regexPattern(), "regexPattern");
        String normalizedValidator = requireNonBlank(command.validatorType(), "validatorType").toUpperCase(Locale.ROOT);
        Map<String, Object> safeConfig = copyConfig(command.validatorConfig());

        // 2. 檢核三段評分合法性，並於落盤前以 RE2/J 與驗證器策略完成語法及規格預檢（防 ReDoS 與無效設定）
        validateScores(command.baseScore(), command.validationBoostScore(), command.contextBoostScore());
        patternRuleReloaderPort.validateRuleDefinition(regexPattern, normalizedValidator, safeConfig);

        // 3. 檢查業務規則代碼唯一性（衝突時拋出 409 對應例外）
        if (patternRuleRepositoryPort.existsByRuleCode(normalizedCode)) {
            throw new DuplicatePatternRuleCodeException(normalizedCode);
        }

        // 4. 組裝自訂規則寫入命令（配發 pattern-UUID 識別碼，builtIn=false）
        SavePatternRuleCommand toSave = new SavePatternRuleCommand(
                new RuleId("pattern-" + UUID.randomUUID()),
                normalizedCode,
                normalizedRegion,
                normalizedCategory,
                command.sensitivityType(),
                regexPattern,
                normalizedValidator,
                safeConfig,
                command.baseScore(),
                command.validationBoostScore(),
                command.contextBoostScore(),
                sanitizeKeywords(command.contextKeywords()),
                false,
                command.enabled(),
                Instant.now()
        );

        // 5. 寫入資料庫並以全部啟用規則觸發 RE2/J 線上快照無鎖熱重載，最後回傳建立完成 DTO
        patternRuleRepositoryPort.save(toSave);
        patternRuleReloaderPort.reload(patternRuleRepositoryPort.findAllEnabled());
        return patternRuleDtoAssembler.toCreatedResult(toSave);
    }

    /**
     * 更新既有 L1 正則偵測規則並即時觸發引擎熱重載。
     *
     * @param command 更新正則規則命令物件
     * @return 更新完成之正則規則結果 DTO
     * @throws NullPointerException         當必要命令物件、{@code ruleId} 或 {@code sensitivityType} 為 {@code null} 時拋出
     * @throws PatternRuleNotFoundException 當查無目標規則識別碼時拋出
     * @throws IllegalArgumentException     當參數、RE2/J 語法或驗證器設定不合法時拋出
     */
    @Override
    public PatternRuleUpdatedResult execute(UpdatePatternRuleCommand command) {
        // 1. 驗證並正規化更新欄位與驗證器參數
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(command.ruleId(), "ruleId must not be null");
        String normalizedRegion = requireNonBlank(command.region(), "region").toUpperCase(Locale.ROOT);
        String normalizedCategory = requireNonBlank(command.category(), "category").toUpperCase(Locale.ROOT);
        Objects.requireNonNull(command.sensitivityType(), "sensitivityType must not be null");
        String regexPattern = requireNonBlank(command.regexPattern(), "regexPattern");
        String normalizedValidator = requireNonBlank(command.validatorType(), "validatorType").toUpperCase(Locale.ROOT);
        Map<String, Object> safeConfig = copyConfig(command.validatorConfig());

        // 2. 預檢三段評分、RE2/J 正則語法與驗證器動態參數設定
        validateScores(command.baseScore(), command.validationBoostScore(), command.contextBoostScore());
        patternRuleReloaderPort.validateRuleDefinition(regexPattern, normalizedValidator, safeConfig);

        // 3. 載入既有規則（查無時拋出 404 對應例外），保留不可變之 ruleCode 與 builtIn 標記
        PatternRuleGottenResult existing = patternRuleRepositoryPort.findById(command.ruleId())
                .orElseThrow(() -> new PatternRuleNotFoundException(
                        "Pattern rule not found: " + command.ruleId().value()));

        // 4. 寫入更新內容、無鎖熱重載線上 RE2/J 快照並回傳更新完成 DTO
        SavePatternRuleCommand toUpdate = new SavePatternRuleCommand(
                existing.ruleId(),
                existing.ruleCode(),
                normalizedRegion,
                normalizedCategory,
                command.sensitivityType(),
                regexPattern,
                normalizedValidator,
                safeConfig,
                command.baseScore(),
                command.validationBoostScore(),
                command.contextBoostScore(),
                sanitizeKeywords(command.contextKeywords()),
                existing.builtIn(),
                command.enabled(),
                Instant.now()
        );
        patternRuleRepositoryPort.save(toUpdate);
        patternRuleReloaderPort.reload(patternRuleRepositoryPort.findAllEnabled());
        return patternRuleDtoAssembler.toUpdatedResult(toUpdate);
    }

    /**
     * 檢核三段風險評分參數（基礎分、演算法校驗加分、上下文加分）皆落於合法區間 {@code [0.0, 1.0]}。
     *
     * @param baseScore            第一段格式初篩基礎分數
     * @param validationBoostScore 第二段演算法校驗加權分數
     * @param contextBoostScore    第三段上下文關鍵字加權分數
     * @throws IllegalArgumentException 當任一分數為 {@code NaN} 或超出範圍時拋出
     */
    private static void validateScores(double baseScore, double validationBoostScore, double contextBoostScore) {
        validateUnitScore(baseScore, "baseScore");
        validateUnitScore(validationBoostScore, "validationBoostScore");
        validateUnitScore(contextBoostScore, "contextBoostScore");
    }

    /**
     * 檢核單一分數數值須介於 {@code 0.0} 與 {@code 1.0} 之間。
     *
     * @param score     待檢核分數
     * @param fieldName 欄位名稱（供錯誤訊息定位用）
     * @throws IllegalArgumentException 當分數為 {@code NaN} 或超出範圍時拋出
     */
    private static void validateUnitScore(double score, String fieldName) {
        if (Double.isNaN(score) || score < 0.0 || score > 1.0) {
            throw new IllegalArgumentException(fieldName + " must be between 0.0 and 1.0");
        }
    }

    /**
     * 防禦性複製驗證器參數映射表為不可變 {@link Map}，避免呼叫端後續異動影響一致性。
     *
     * @param config 原始驗證器參數設定（可為 {@code null}）
     * @return 不可變之驗證器參數映射表
     */
    private static Map<String, Object> copyConfig(Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return Map.of();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(config));
    }

    /**
     * 清理上下文關鍵字清單（過濾 {@code null} 與空白項目、去除前後空白並去重）。
     *
     * @param keywords 原始上下文關鍵字清單（可為 {@code null}）
     * @return 不可變之清理後關鍵字清單
     */
    private static List<String> sanitizeKeywords(List<String> keywords) {
        if (keywords == null || keywords.isEmpty()) {
            return List.of();
        }
        return keywords.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    /**
     * 檢核必要字串欄位不得為 {@code null} 或空白，並回傳去除前後空白之正規化字串。
     *
     * @param value     待檢核字串
     * @param fieldName 欄位名稱（供錯誤訊息定位用）
     * @return 去除前後空白之非空字串
     * @throws IllegalArgumentException 當字串為 {@code null} 或僅含空白時拋出
     */
    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
        return value.trim();
    }
}
