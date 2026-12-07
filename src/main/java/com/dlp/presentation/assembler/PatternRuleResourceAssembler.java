package com.dlp.presentation.assembler;

import com.dlp.application.shared.command.CreatePatternRuleCommand;
import com.dlp.application.shared.command.UpdatePatternRuleCommand;
import com.dlp.application.shared.dto.PatternRuleCreatedResult;
import com.dlp.application.shared.dto.PatternRuleUpdatedResult;
import com.dlp.application.shared.vo.RuleId;
import com.dlp.application.shared.view.PatternRuleGottenView;
import com.dlp.application.shared.view.PatternRuleSearchedView;
import com.dlp.application.shared.view.PatternValidatorSearchedView;
import com.dlp.presentation.resource.in.CreatePatternRuleResource;
import com.dlp.presentation.resource.in.UpdatePatternRuleResource;
import com.dlp.presentation.resource.out.PatternRuleCreatedResource;
import com.dlp.presentation.resource.out.PatternRuleListedResource;
import com.dlp.presentation.resource.out.PatternRuleRetrievedResource;
import com.dlp.presentation.resource.out.PatternRuleUpdatedResource;
import com.dlp.presentation.resource.out.PatternValidatorListedResource;
import com.dlp.presentation.resource.out.PatternValidatorRetrievedResource;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * L1 正則偵測規則與驗證器表現層防腐組裝器（Anti-Corruption Layer Assembler）。
 * <p>
 * 嚴格隔離表現層純資料載體（Resource）與應用層 Command／DTO／View，
 * 確保所有請求與回應載體內部皆不含轉換邏輯。
 */
@Component
public class PatternRuleResourceAssembler {

    /**
     * 將建立正則規則請求載體轉換為應用層命令物件。
     */
    public CreatePatternRuleCommand toCreateCommand(CreatePatternRuleResource resource) {
        Objects.requireNonNull(resource, "resource must not be null");
        return new CreatePatternRuleCommand(
                resource.ruleCode(),
                resource.region(),
                resource.category(),
                resource.sensitivityType(),
                resource.regexPattern(),
                resource.validatorType(),
                copyConfig(resource.validatorConfig()),
                resource.baseScore(),
                resource.validationBoostScore(),
                resource.contextBoostScore(),
                resource.contextKeywords() == null ? List.of() : List.copyOf(resource.contextKeywords()),
                resource.enabled() == null || resource.enabled()
        );
    }

    /**
     * 將更新正則規則請求載體與路徑識別碼轉換為應用層命令物件。
     */
    public UpdatePatternRuleCommand toUpdateCommand(String ruleId, UpdatePatternRuleResource resource) {
        Objects.requireNonNull(resource, "resource must not be null");
        return new UpdatePatternRuleCommand(
                new RuleId(ruleId),
                resource.region(),
                resource.category(),
                resource.sensitivityType(),
                resource.regexPattern(),
                resource.validatorType(),
                copyConfig(resource.validatorConfig()),
                resource.baseScore(),
                resource.validationBoostScore(),
                resource.contextBoostScore(),
                resource.contextKeywords() == null ? List.of() : List.copyOf(resource.contextKeywords()),
                Boolean.TRUE.equals(resource.enabled())
        );
    }

    /**
     * 將建立完成的正則規則 DTO 轉換為回應載體。
     */
    public PatternRuleCreatedResource toCreatedResource(PatternRuleCreatedResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new PatternRuleCreatedResource(
                result.ruleId().value(),
                result.ruleCode(),
                result.region(),
                result.category(),
                result.sensitivityType(),
                result.regexPattern(),
                result.validatorType(),
                copyConfig(result.validatorConfig()),
                result.baseScore(),
                result.validationBoostScore(),
                result.contextBoostScore(),
                result.contextKeywords(),
                result.builtIn(),
                result.enabled(),
                result.updatedAt()
        );
    }

    /**
     * 將更新完成的正則規則 DTO 轉換為回應載體。
     */
    public PatternRuleUpdatedResource toUpdatedResource(PatternRuleUpdatedResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new PatternRuleUpdatedResource(
                result.ruleId().value(),
                result.ruleCode(),
                result.region(),
                result.category(),
                result.sensitivityType(),
                result.regexPattern(),
                result.validatorType(),
                copyConfig(result.validatorConfig()),
                result.baseScore(),
                result.validationBoostScore(),
                result.contextBoostScore(),
                result.contextKeywords(),
                result.builtIn(),
                result.enabled(),
                result.updatedAt()
        );
    }

    /**
     * 將單筆正則規則投影視圖轉換為回應載體。
     */
    public PatternRuleRetrievedResource toRetrievedResource(PatternRuleGottenView view) {
        Objects.requireNonNull(view, "view must not be null");
        return new PatternRuleRetrievedResource(
                view.ruleId(),
                view.ruleCode(),
                view.region(),
                view.category(),
                view.sensitivityType(),
                view.regexPattern(),
                view.validatorType(),
                copyConfig(view.validatorConfig()),
                view.baseScore(),
                view.validationBoostScore(),
                view.contextBoostScore(),
                view.contextKeywords(),
                view.builtIn(),
                view.enabled(),
                view.updatedAt()
        );
    }

    /**
     * 將正則規則清單投影視圖轉換為清單回應載體。
     */
    public PatternRuleListedResource toListedResource(PatternRuleSearchedView searchedView) {
        Objects.requireNonNull(searchedView, "searchedView must not be null");
        List<PatternRuleRetrievedResource> items = searchedView.items().stream()
                .map(this::toRetrievedResource)
                .toList();
        return new PatternRuleListedResource(items, searchedView.totalCount());
    }

    /**
     * 將可用驗證器清單投影視圖轉換為回應載體。
     */
    public PatternValidatorListedResource toValidatorListedResource(PatternValidatorSearchedView searchedView) {
        Objects.requireNonNull(searchedView, "searchedView must not be null");
        List<PatternValidatorRetrievedResource> items = searchedView.items().stream()
                .map(v -> new PatternValidatorRetrievedResource(
                        v.code(),
                        v.description(),
                        v.configSchema()
                ))
                .toList();
        return new PatternValidatorListedResource(items, searchedView.totalCount());
    }

    private static Map<String, Object> copyConfig(Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return Map.of();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(config));
    }
}
