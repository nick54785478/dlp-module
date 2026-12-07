package com.dlp.presentation.assembler;

import com.dlp.application.shared.command.CreatePolicyCommand;
import com.dlp.application.shared.command.UpdatePolicyCommand;
import com.dlp.application.shared.dto.PolicyCreatedResult;
import com.dlp.application.shared.dto.PolicyUpdatedResult;
import com.dlp.application.shared.vo.PolicyId;
import com.dlp.application.shared.vo.RiskThreshold;
import com.dlp.application.shared.view.PolicyGottenView;
import com.dlp.application.shared.view.PolicySearchedView;
import com.dlp.presentation.resource.in.CreatePolicyResource;
import com.dlp.presentation.resource.in.UpdatePolicyResource;
import com.dlp.presentation.resource.out.PolicyCreatedResource;
import com.dlp.presentation.resource.out.PolicyListedResource;
import com.dlp.presentation.resource.out.PolicyRetrievedResource;
import com.dlp.presentation.resource.out.PolicyUpdatedResource;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 防護策略表現層防腐組裝器（Anti-Corruption Layer Assembler）。
 * <p>
 * 專責處理策略管理 API 的請求載體與應用層命令之間，以及應用層 DTO／View 與回應載體之間的轉換。
 */
@Component
public class PolicyResourceAssembler {

    /**
     * 將建立策略請求載體轉換為應用層命令。
     *
     * @param resource 建立策略請求載體
     * @return 建立策略命令物件
     */
    public CreatePolicyCommand toCreateCommand(CreatePolicyResource resource) {
        Objects.requireNonNull(resource, "resource must not be null");
        return new CreatePolicyCommand(
                resource.name(),
                resource.description(),
                resource.enabled(),
                resource.enabledTypes(),
                new RiskThreshold(
                        resource.auditThreshold(),
                        resource.maskThreshold(),
                        resource.blockThreshold()
                ),
                resource.defaultAction(),
                resource.maskingMode()
        );
    }

    /**
     * 將更新策略請求載體與路徑識別碼轉換為應用層命令。
     *
     * @param policyId 目標策略識別碼字串
     * @param resource 更新策略請求載體
     * @return 更新策略命令物件
     */
    public UpdatePolicyCommand toUpdateCommand(String policyId, UpdatePolicyResource resource) {
        Objects.requireNonNull(resource, "resource must not be null");
        return new UpdatePolicyCommand(
                new PolicyId(policyId),
                resource.name(),
                resource.description(),
                resource.enabled(),
                resource.enabledTypes(),
                new RiskThreshold(
                        resource.auditThreshold(),
                        resource.maskThreshold(),
                        resource.blockThreshold()
                ),
                resource.defaultAction(),
                resource.maskingMode()
        );
    }

    /**
     * 將新建結果 DTO 轉為策略建立回應載體。
     *
     * @param result 新建策略結果 DTO
     * @return 策略建立回應載體
     */
    public PolicyCreatedResource toCreatedResource(PolicyCreatedResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new PolicyCreatedResource(
                result.policyId().value(),
                result.name(),
                result.description(),
                result.enabled(),
                result.enabledTypes(),
                result.riskThreshold().auditThreshold(),
                result.riskThreshold().maskThreshold(),
                result.riskThreshold().blockThreshold(),
                result.defaultAction(),
                result.maskingMode(),
                result.updatedAt()
        );
    }

    /**
     * 將更新結果 DTO 轉為策略更新回應載體。
     *
     * @param result 更新策略結果 DTO
     * @return 策略更新回應載體
     */
    public PolicyUpdatedResource toUpdatedResource(PolicyUpdatedResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new PolicyUpdatedResource(
                result.policyId().value(),
                result.name(),
                result.description(),
                result.enabled(),
                result.enabledTypes(),
                result.riskThreshold().auditThreshold(),
                result.riskThreshold().maskThreshold(),
                result.riskThreshold().blockThreshold(),
                result.defaultAction(),
                result.maskingMode(),
                result.updatedAt()
        );
    }

    /**
     * 將單筆查詢視圖轉為策略查詢回應載體。
     *
     * @param view 單一策略讀取視圖
     * @return 策略查詢回應載體
     */
    public PolicyRetrievedResource toRetrievedResource(PolicyGottenView view) {
        Objects.requireNonNull(view, "view must not be null");
        return new PolicyRetrievedResource(
                view.policyId(),
                view.name(),
                view.description(),
                view.enabled(),
                view.enabledTypes(),
                view.auditThreshold(),
                view.maskThreshold(),
                view.blockThreshold(),
                view.defaultAction(),
                view.maskingMode(),
                view.updatedAt()
        );
    }

    /**
     * 將多筆策略檢索視圖轉為策略清單回應載體。
     *
     * @param searchedView 策略清單檢索視圖
     * @return 策略清單回應載體
     */
    public PolicyListedResource toListedResource(PolicySearchedView searchedView) {
        Objects.requireNonNull(searchedView, "searchedView must not be null");
        List<PolicyRetrievedResource> items = searchedView.items().stream()
                .map(this::toRetrievedResource)
                .toList();
        return new PolicyListedResource(items, searchedView.totalCount());
    }
}
