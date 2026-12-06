package com.dlp.application.port.in;

import com.dlp.application.shared.command.UpsertPolicyRuleCommand;
import com.dlp.application.shared.dto.PolicyRuleOverrideGottenResult;
import com.dlp.application.shared.exception.PolicyNotFoundException;

/**
 * 新增或更新策略級規則覆寫入站埠（Inbound Port / UseCase）。
 * <p>
 * 驗證目標防護策略存在與三段分數合法後，針對指定 {@code (policyId, sensitivityType)}
 * 執行冪等寫入或更新，並使快取即時失效以於下次掃描立即生效。
 */
public interface UpsertPolicyRuleUseCase {

    /**
     * 執行策略級規則覆寫之冪等新增或更新。
     *
     * @param command 策略規則覆寫命令物件
     * @return 儲存完成之策略規則覆寫 DTO
     * @throws PolicyNotFoundException  當目標防護策略不存在時拋出
     * @throws IllegalArgumentException 當任何分數超出 0.0 ~ 1.0 或必要參數不合法時拋出
     */
    PolicyRuleOverrideGottenResult execute(UpsertPolicyRuleCommand command);
}
