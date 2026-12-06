package com.dlp.presentation.assembler;

import com.dlp.application.shared.command.UpsertPolicyRuleCommand;
import com.dlp.application.shared.dto.PolicyRuleOverrideGottenResult;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.view.PolicyRuleOverrideGottenView;
import com.dlp.application.shared.view.PolicyRuleOverrideSearchedView;
import com.dlp.presentation.resource.in.UpsertPolicyRuleResource;
import com.dlp.presentation.resource.out.PolicyRuleListedResource;
import com.dlp.presentation.resource.out.PolicyRuleRetrievedResource;
import com.dlp.presentation.resource.out.PolicyRuleUpsertedResource;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 策略級規則覆寫表現層防腐組裝器（Anti-Corruption Layer Assembler）。
 * <p>
 * 隔離外部 HTTP 請求／回應載體（Resource）與應用層 Command／DTO／View，
 * 確保所有 Resource 維持純資料載體職責。
 */
@Component
public class PolicyRuleResourceAssembler {

    /**
     * 將策略規則覆寫請求載體與路徑參數轉換為應用層命令物件。
     *
     * @param policyId        路徑中之目標策略識別碼
     * @param sensitivityType 路徑中之目標機敏大類
     * @param resource        請求載體
     * @return 應用層覆寫命令物件
     */
    public UpsertPolicyRuleCommand toUpsertCommand(
            String policyId,
            SensitivityType sensitivityType,
            UpsertPolicyRuleResource resource
    ) {
        Objects.requireNonNull(resource, "resource must not be null");
        return new UpsertPolicyRuleCommand(
                new PolicyId(policyId),
                sensitivityType,
                resource.enabled() == null || resource.enabled(),
                resource.baseScore(),
                resource.validationBoostScore(),
                resource.contextBoostScore(),
                resource.contextKeywords() == null ? List.of() : List.copyOf(resource.contextKeywords())
        );
    }

    /**
     * 將儲存完成之策略規則覆寫 DTO 轉換為回應載體。
     *
     * @param result 策略規則覆寫 DTO
     * @return 儲存完成回應載體
     */
    public PolicyRuleUpsertedResource toUpsertedResource(PolicyRuleOverrideGottenResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new PolicyRuleUpsertedResource(
                result.ruleId().value(),
                result.policyId().value(),
                result.sensitivityType(),
                result.enabled(),
                result.baseScore(),
                result.validationBoostScore(),
                result.contextBoostScore(),
                result.contextKeywords(),
                result.updatedAt()
        );
    }

    /**
     * 將單筆策略規則覆寫唯讀視圖轉換為回應載體。
     *
     * @param view 單筆規則覆寫投影視圖
     * @return 單筆規則覆寫回應載體
     */
    public PolicyRuleRetrievedResource toRetrievedResource(PolicyRuleOverrideGottenView view) {
        Objects.requireNonNull(view, "view must not be null");
        return new PolicyRuleRetrievedResource(
                view.ruleId(),
                view.policyId(),
                view.sensitivityType(),
                view.enabled(),
                view.baseScore(),
                view.validationBoostScore(),
                view.contextBoostScore(),
                view.contextKeywords(),
                view.updatedAt()
        );
    }

    /**
     * 將策略規則覆寫清單投影視圖轉換為清單回應載體。
     *
     * @param searchedView 清單投影視圖
     * @return 策略規則覆寫清單回應載體
     */
    public PolicyRuleListedResource toListedResource(PolicyRuleOverrideSearchedView searchedView) {
        Objects.requireNonNull(searchedView, "searchedView must not be null");
        List<PolicyRuleRetrievedResource> items = searchedView.items().stream()
                .map(this::toRetrievedResource)
                .toList();
        return new PolicyRuleListedResource(searchedView.policyId(), items, searchedView.totalCount());
    }
}
