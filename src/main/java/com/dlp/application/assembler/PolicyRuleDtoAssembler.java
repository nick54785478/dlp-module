package com.dlp.application.assembler;

import com.dlp.application.shared.command.SavePolicyRuleCommand;
import com.dlp.application.shared.dto.PolicyRuleOverrideGottenResult;
import com.dlp.application.shared.dto.PolicyRuleUpsertedResult;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.view.PolicyRuleOverrideGottenView;
import com.dlp.application.shared.view.PolicyRuleOverrideSearchedView;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 策略級規則覆寫資料組裝器（Application Layer Assembler）。
 * <p>
 * 嚴守 DTO／View 純資料載體規範，集中負責 {@link PolicyRuleOverrideGottenResult} 與
 * 唯讀投影視圖（{@link PolicyRuleOverrideGottenView}、{@link PolicyRuleOverrideSearchedView}）之間的轉換。
 */
@Component
public class PolicyRuleDtoAssembler {

    /**
     * 將持久化寫入命令組裝為策略級規則覆寫儲存完成結果 DTO。
     *
     * @param command 已完成持久化之策略規則覆寫命令
     * @return 策略級規則覆寫儲存完成結果 DTO
     */
    public PolicyRuleUpsertedResult toUpsertedResult(SavePolicyRuleCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return new PolicyRuleUpsertedResult(
                command.ruleId(),
                command.policyId(),
                command.sensitivityType(),
                command.enabled(),
                command.baseScore(),
                command.validationBoostScore(),
                command.contextBoostScore(),
                command.contextKeywords() == null ? List.of() : List.copyOf(command.contextKeywords()),
                command.updatedAt()
        );
    }

    /**
     * 將單筆策略規則覆寫 DTO 轉換為唯讀投影視圖。
     *
     * @param result 策略規則覆寫 DTO
     * @return 單筆策略規則覆寫投影視圖
     */
    public PolicyRuleOverrideGottenView toView(PolicyRuleOverrideGottenResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new PolicyRuleOverrideGottenView(
                result.ruleId().value(),
                result.policyId().value(),
                result.sensitivityType(),
                result.enabled(),
                result.baseScore(),
                result.validationBoostScore(),
                result.contextBoostScore(),
                result.contextKeywords() == null ? List.of() : List.copyOf(result.contextKeywords()),
                result.updatedAt()
        );
    }

    /**
     * 將指定策略之覆寫 DTO 清單組裝為清單唯讀投影視圖。
     *
     * @param policyId 所屬防護策略識別碼
     * @param items    該策略下之規則覆寫 DTO 清單
     * @return 策略規則覆寫清單投影視圖
     */
    public PolicyRuleOverrideSearchedView toSearchedView(
            PolicyId policyId,
            List<PolicyRuleOverrideGottenResult> items
    ) {
        Objects.requireNonNull(policyId, "policyId must not be null");
        List<PolicyRuleOverrideGottenView> views = items == null
                ? List.of()
                : items.stream().map(this::toView).toList();
        return new PolicyRuleOverrideSearchedView(policyId.value(), views, views.size());
    }
}
