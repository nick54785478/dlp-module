package com.dlp.application.service;

import com.dlp.application.assembler.PolicyDtoAssembler;
import com.dlp.application.port.in.CreatePolicyUseCase;
import com.dlp.application.port.in.UpdatePolicyUseCase;
import com.dlp.application.port.out.PolicyRepositoryPort;
import com.dlp.application.shared.command.CreatePolicyCommand;
import com.dlp.application.shared.command.SavePolicyCommand;
import com.dlp.application.shared.command.UpdatePolicyCommand;
import com.dlp.application.shared.dto.PolicyCreatedResult;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.dto.PolicyUpdatedResult;
import com.dlp.application.shared.exception.DuplicatePolicyNameException;
import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.vo.PolicyId;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DLP 防護策略寫入端應用服務（CQRS CommandService）。
 * <p>
 * 實作 {@link CreatePolicyUseCase} 與 {@link UpdatePolicyUseCase}，
 * 負責檢核策略名稱唯一性、必填參數完整性並透過 {@link PolicyRepositoryPort} 完成策略持久化，
 * 並以專屬寫入結果 DTO（{@link PolicyCreatedResult}、{@link PolicyUpdatedResult}）回傳。
 */
@Service
@Transactional
public class PolicyCommandService implements CreatePolicyUseCase, UpdatePolicyUseCase {

    private final PolicyRepositoryPort policyRepositoryPort;
    private final PolicyDtoAssembler policyDtoAssembler;

    /**
     * 建立防護策略寫入端服務。
     *
     * @param policyRepositoryPort 防護策略持久化出站埠
     * @param policyDtoAssembler   防護策略應用層資料組裝器
     */
    public PolicyCommandService(
            PolicyRepositoryPort policyRepositoryPort,
            PolicyDtoAssembler policyDtoAssembler
    ) {
        this.policyRepositoryPort = Objects.requireNonNull(policyRepositoryPort, "policyRepositoryPort must not be null");
        this.policyDtoAssembler = Objects.requireNonNull(policyDtoAssembler, "policyDtoAssembler must not be null");
    }

    /**
     * 建立新的 DLP 防護策略。
     *
     * @param command 建立策略命令物件
     * @return 新建完成之防護策略結果 DTO
     * @throws IllegalArgumentException     當必要參數缺失或為空白時拋出
     * @throws DuplicatePolicyNameException 當策略名稱已存在時拋出
     */
    @Override
    public PolicyCreatedResult execute(CreatePolicyCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        String normalizedName = requireNonBlank(command.name(), "name");
        Objects.requireNonNull(command.riskThreshold(), "riskThreshold must not be null");
        Objects.requireNonNull(command.defaultAction(), "defaultAction must not be null");
        Objects.requireNonNull(command.maskingMode(), "maskingMode must not be null");

        if (policyRepositoryPort.existsByName(normalizedName)) {
            throw new DuplicatePolicyNameException(normalizedName);
        }

        SavePolicyCommand toSave = new SavePolicyCommand(
                new PolicyId("policy-" + UUID.randomUUID()),
                normalizedName,
                command.description() == null ? "" : command.description().trim(),
                command.enabled(),
                command.enabledTypes() == null ? Set.of() : Set.copyOf(command.enabledTypes()),
                command.riskThreshold(),
                command.defaultAction(),
                command.maskingMode(),
                Instant.now()
        );
        policyRepositoryPort.save(toSave);
        return policyDtoAssembler.toCreatedResult(toSave);
    }

    /**
     * 更新既有的 DLP 防護策略。
     *
     * @param command 更新策略命令物件
     * @return 更新完成之防護策略結果 DTO
     * @throws PolicyNotFoundException      當查無目標策略識別碼時拋出
     * @throws DuplicatePolicyNameException 當更改後的策略名稱與其他策略衝突時拋出
     */
    @Override
    public PolicyUpdatedResult execute(UpdatePolicyCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(command.policyId(), "policyId must not be null");
        String normalizedName = requireNonBlank(command.name(), "name");
        Objects.requireNonNull(command.riskThreshold(), "riskThreshold must not be null");
        Objects.requireNonNull(command.defaultAction(), "defaultAction must not be null");
        Objects.requireNonNull(command.maskingMode(), "maskingMode must not be null");

        PolicyGottenResult existing = policyRepositoryPort.findById(command.policyId())
                .orElseThrow(() -> new PolicyNotFoundException(
                        "DLP policy not found: " + command.policyId().value()));

        if (!existing.name().equals(normalizedName) && policyRepositoryPort.existsByName(normalizedName)) {
            throw new DuplicatePolicyNameException(normalizedName);
        }

        SavePolicyCommand toUpdate = new SavePolicyCommand(
                existing.policyId(),
                normalizedName,
                command.description() == null ? "" : command.description().trim(),
                command.enabled(),
                command.enabledTypes() == null ? Set.of() : Set.copyOf(command.enabledTypes()),
                command.riskThreshold(),
                command.defaultAction(),
                command.maskingMode(),
                Instant.now()
        );
        policyRepositoryPort.save(toUpdate);
        return policyDtoAssembler.toUpdatedResult(toUpdate);
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
        return value.trim();
    }
}
