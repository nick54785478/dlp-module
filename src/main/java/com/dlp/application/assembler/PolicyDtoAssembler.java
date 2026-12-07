package com.dlp.application.assembler;

import com.dlp.application.shared.command.SavePolicyCommand;
import com.dlp.application.shared.dto.PolicyCreatedResult;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.dto.PolicySearchedResult;
import com.dlp.application.shared.dto.PolicyUpdatedResult;
import com.dlp.application.shared.view.PolicyGottenView;
import com.dlp.application.shared.view.PolicySearchedView;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 防護策略應用層資料組裝器（Assembler）。
 * <p>
 * 專責執行策略 DTO（{@link PolicyGottenResult}、{@link PolicySearchedResult}）
 * 與讀取投影視圖（{@link PolicyGottenView}、{@link PolicySearchedView}）之間的轉換，
 * 確保 DTO 與 View 維持純資料載體職責。
 */
@Component
public class PolicyDtoAssembler {

    /**
     * 將新建持久化命令組裝為防護策略建立完成結果 DTO。
     *
     * @param command 已完成持久化之策略寫入命令
     * @return 防護策略建立完成結果 DTO
     */
    public PolicyCreatedResult toCreatedResult(SavePolicyCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return new PolicyCreatedResult(
                command.policyId(),
                command.name(),
                command.description(),
                command.enabled(),
                command.enabledTypes(),
                command.riskThreshold(),
                command.defaultAction(),
                command.maskingMode(),
                command.updatedAt()
        );
    }

    /**
     * 將更新持久化命令組裝為防護策略更新完成結果 DTO。
     *
     * @param command 已完成持久化之策略寫入命令
     * @return 防護策略更新完成結果 DTO
     */
    public PolicyUpdatedResult toUpdatedResult(SavePolicyCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return new PolicyUpdatedResult(
                command.policyId(),
                command.name(),
                command.description(),
                command.enabled(),
                command.enabledTypes(),
                command.riskThreshold(),
                command.defaultAction(),
                command.maskingMode(),
                command.updatedAt()
        );
    }

    /**
     * 將單筆防護策略 DTO 組裝為唯讀投影視圖。
     *
     * @param result 防護策略 DTO
     * @return 防護策略讀取投影視圖
     */
    public PolicyGottenView toView(PolicyGottenResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new PolicyGottenView(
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
     * 將多筆防護策略檢索結果 DTO 組裝為清單投影視圖。
     *
     * @param result 防護策略檢索結果 DTO
     * @return 防護策略清單投影視圖
     */
    public PolicySearchedView toSearchedView(PolicySearchedResult result) {
        Objects.requireNonNull(result, "result must not be null");
        List<PolicyGottenView> views = result.items().stream()
                .map(this::toView)
                .toList();
        return new PolicySearchedView(views, result.totalCount());
    }
}
