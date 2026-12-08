package com.dlp.application.service;

import com.dlp.application.assembler.PolicyRuleDtoAssembler;
import com.dlp.application.port.in.DeletePolicyRuleUseCase;
import com.dlp.application.port.in.UpsertPolicyRuleUseCase;
import com.dlp.application.port.out.PolicyRepositoryPort;
import com.dlp.application.port.out.PolicyRuleRepositoryPort;
import com.dlp.application.shared.command.DeletePolicyRuleCommand;
import com.dlp.application.shared.command.SavePolicyRuleCommand;
import com.dlp.application.shared.command.UpsertPolicyRuleCommand;
import com.dlp.application.shared.dto.PolicyRuleOverrideGottenResult;
import com.dlp.application.shared.dto.PolicyRuleUpsertedResult;
import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.exception.PolicyRuleNotFoundException;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RuleId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 策略級規則覆寫寫入端應用服務（CQRS CommandService）。
 * <p>
 * 實作 {@link UpsertPolicyRuleUseCase} 與 {@link DeletePolicyRuleUseCase}，
 * 負責驗證目標防護策略存在性、三段計分參數範圍與關鍵字清理，並透過 {@link PolicyRuleRepositoryPort}
 * 完成持久化與策略覆寫快取淘汰。
 */
@Service
@Transactional
public class PolicyRuleCommandService implements UpsertPolicyRuleUseCase, DeletePolicyRuleUseCase {

    private final PolicyRepositoryPort policyRepositoryPort;
    private final PolicyRuleRepositoryPort policyRuleRepositoryPort;
    private final PolicyRuleDtoAssembler policyRuleDtoAssembler;

    /**
     * 建立策略級規則覆寫寫入端服務。
     *
     * @param policyRepositoryPort     防護策略持久化出站埠（驗證策略存在性）
     * @param policyRuleRepositoryPort 策略規則覆寫持久化出站埠
     * @param policyRuleDtoAssembler   策略規則覆寫應用層資料組裝器
     */
    public PolicyRuleCommandService(
            PolicyRepositoryPort policyRepositoryPort,
            PolicyRuleRepositoryPort policyRuleRepositoryPort,
            PolicyRuleDtoAssembler policyRuleDtoAssembler
    ) {
        this.policyRepositoryPort = Objects.requireNonNull(
                policyRepositoryPort, "policyRepositoryPort must not be null");
        this.policyRuleRepositoryPort = Objects.requireNonNull(
                policyRuleRepositoryPort, "policyRuleRepositoryPort must not be null");
        this.policyRuleDtoAssembler = Objects.requireNonNull(
                policyRuleDtoAssembler, "policyRuleDtoAssembler must not be null");
    }

    /**
     * 冪等新增或更新指定策略針對單一機敏分類的規則覆寫設定。
     *
     * @param command 策略規則覆寫命令物件
     * @return 儲存完成之策略規則覆寫結果 DTO
     * @throws NullPointerException     當命令物件、策略識別碼或機敏大類為 {@code null} 時拋出
     * @throws PolicyNotFoundException  當目標防護策略不存在時拋出
     * @throws IllegalArgumentException 當分數範圍超出 0.0 ~ 1.0 時拋出
     */
    @Override
    public PolicyRuleUpsertedResult execute(UpsertPolicyRuleCommand command) {
        // 1. 驗證必要參數、三段評分範圍（0.0 ~ 1.0）並確認目標策略存在
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(command.policyId(), "policyId must not be null");
        Objects.requireNonNull(command.sensitivityType(), "sensitivityType must not be null");
        validateScores(command.baseScore(), command.validationBoostScore(), command.contextBoostScore());
        ensurePolicyExists(command.policyId());

        // 2. 依 (policyId, sensitivityType) 查驗既有覆寫：存在則沿用原 ruleId 執行更新，否則配發新識別碼
        RuleId ruleId = policyRuleRepositoryPort
                .findByPolicyIdAndSensitivityType(command.policyId(), command.sensitivityType())
                .map(PolicyRuleOverrideGottenResult::ruleId)
                .orElseGet(() -> new RuleId("prule-" + UUID.randomUUID()));

        // 3. 清理上下文關鍵字並寫入資料庫（Adapter 層同步淘汰策略覆寫快取），再組裝儲存完成結果 DTO
        SavePolicyRuleCommand toSave = new SavePolicyRuleCommand(
                ruleId,
                command.policyId(),
                command.sensitivityType(),
                command.enabled(),
                command.baseScore(),
                command.validationBoostScore(),
                command.contextBoostScore(),
                sanitizeKeywords(command.contextKeywords()),
                Instant.now()
        );
        policyRuleRepositoryPort.save(toSave);
        return policyRuleDtoAssembler.toUpsertedResult(toSave);
    }

    /**
     * 移除指定策略對單一機敏分類的覆寫設定，恢復沿用全域預設規則。
     *
     * @param command 刪除策略規則覆寫命令物件
     * @throws NullPointerException        當命令物件、策略識別碼或機敏大類為 {@code null} 時拋出
     * @throws PolicyNotFoundException     當目標防護策略不存在時拋出
     * @throws PolicyRuleNotFoundException 當該策略下查無該分類之覆寫設定時拋出
     */
    @Override
    public void execute(DeletePolicyRuleCommand command) {
        // 1. 驗證必要參數並確認目標策略存在
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(command.policyId(), "policyId must not be null");
        Objects.requireNonNull(command.sensitivityType(), "sensitivityType must not be null");
        ensurePolicyExists(command.policyId());

        // 2. 確認該策略確實存在指定分類之覆寫條目（不存在時回傳 404 對應例外）
        policyRuleRepositoryPort
                .findByPolicyIdAndSensitivityType(command.policyId(), command.sensitivityType())
                .orElseThrow(() -> new PolicyRuleNotFoundException(
                        "Policy rule override not found: policyId=" + command.policyId().value()
                                + ", sensitivityType=" + command.sensitivityType().name()));

        // 3. 刪除覆寫條目並同步淘汰該策略之快取，使後續掃描恢復沿用全域預設規則
        policyRuleRepositoryPort.deleteByPolicyIdAndSensitivityType(command.policyId(), command.sensitivityType());
    }

    /**
     * 檢核目標防護策略是否存在於系統中。
     *
     * @param policyId 目標防護策略識別碼
     * @throws PolicyNotFoundException 當查無指定策略時拋出
     */
    private void ensurePolicyExists(PolicyId policyId) {
        if (policyRepositoryPort.findById(policyId).isEmpty()) {
            throw new PolicyNotFoundException("DLP policy not found: " + policyId.value());
        }
    }

    /**
     * 檢核三段風險評分參數（基礎分、演算法校驗加分、上下文加分）皆落於合法區間 {@code [0.0, 1.0]}。
     *
     * @param baseScore            第一段格式初篩基礎分數
     * @param validationBoostScore 第二段演算法校驗加權分數
     * @param contextBoostScore    第三段上下文關鍵字加權分數
     * @throws IllegalArgumentException 當任一分數為 {@code NaN} 或超出 {@code [0.0, 1.0]} 時拋出
     */
    private static void validateScores(double baseScore, double validationBoostScore, double contextBoostScore) {
        validateUnitScore(baseScore, "baseScore");
        validateUnitScore(validationBoostScore, "validationBoostScore");
        validateUnitScore(contextBoostScore, "contextBoostScore");
    }

    /**
     * 檢核單一分數數值須為合法有限值且介於 {@code 0.0} 與 {@code 1.0} 之間。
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
}
