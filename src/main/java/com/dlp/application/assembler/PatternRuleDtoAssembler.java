package com.dlp.application.assembler;

import com.dlp.application.shared.command.SavePatternRuleCommand;
import com.dlp.application.shared.dto.PatternRuleCreatedResult;
import com.dlp.application.shared.dto.PatternRuleGottenResult;
import com.dlp.application.shared.dto.PatternRuleSearchedResult;
import com.dlp.application.shared.dto.PatternRuleUpdatedResult;
import com.dlp.application.shared.dto.PatternValidatorGottenResult;
import com.dlp.application.shared.view.PatternRuleGottenView;
import com.dlp.application.shared.view.PatternRuleSearchedView;
import com.dlp.application.shared.view.PatternValidatorGottenView;
import com.dlp.application.shared.view.PatternValidatorSearchedView;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * L1 正則偵測規則與驗證器資料組裝器（Application Layer Assembler）。
 * <p>
 * 嚴格遵守 DTO／View 純資料載體原則，集中負責 DTO 與唯讀投影視圖（View）之間的轉換。
 */
@Component
public class PatternRuleDtoAssembler {

    /**
     * 將新建持久化命令組裝為正則規則建立完成結果 DTO。
     *
     * @param command 已完成持久化之正則規則寫入命令
     * @return 正則規則建立完成結果 DTO
     */
    public PatternRuleCreatedResult toCreatedResult(SavePatternRuleCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Map<String, Object> safeConfig = command.validatorConfig() == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(command.validatorConfig()));
        return new PatternRuleCreatedResult(
                command.ruleId(),
                command.ruleCode(),
                command.region(),
                command.category(),
                command.sensitivityType(),
                command.regexPattern(),
                command.validatorType(),
                safeConfig,
                command.baseScore(),
                command.validationBoostScore(),
                command.contextBoostScore(),
                command.contextKeywords() == null ? List.of() : List.copyOf(command.contextKeywords()),
                command.builtIn(),
                command.enabled(),
                command.updatedAt()
        );
    }

    /**
     * 將更新持久化命令組裝為正則規則更新完成結果 DTO。
     *
     * @param command 已完成持久化之正則規則寫入命令
     * @return 正則規則更新完成結果 DTO
     */
    public PatternRuleUpdatedResult toUpdatedResult(SavePatternRuleCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Map<String, Object> safeConfig = command.validatorConfig() == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(command.validatorConfig()));
        return new PatternRuleUpdatedResult(
                command.ruleId(),
                command.ruleCode(),
                command.region(),
                command.category(),
                command.sensitivityType(),
                command.regexPattern(),
                command.validatorType(),
                safeConfig,
                command.baseScore(),
                command.validationBoostScore(),
                command.contextBoostScore(),
                command.contextKeywords() == null ? List.of() : List.copyOf(command.contextKeywords()),
                command.builtIn(),
                command.enabled(),
                command.updatedAt()
        );
    }

    /**
     * 將單筆正則規則 DTO 轉換為唯讀投影視圖。
     *
     * @param result 正則規則 DTO
     * @return 正則規則唯讀投影視圖
     */
    public PatternRuleGottenView toView(PatternRuleGottenResult result) {
        Objects.requireNonNull(result, "result must not be null");
        Map<String, Object> safeConfig = result.validatorConfig() == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(result.validatorConfig()));
        return new PatternRuleGottenView(
                result.ruleId().value(),
                result.ruleCode(),
                result.region(),
                result.category(),
                result.sensitivityType(),
                result.regexPattern(),
                result.validatorType(),
                safeConfig,
                result.baseScore(),
                result.validationBoostScore(),
                result.contextBoostScore(),
                result.contextKeywords() == null ? List.of() : List.copyOf(result.contextKeywords()),
                result.builtIn(),
                result.enabled(),
                result.updatedAt()
        );
    }

    /**
     * 將正則規則檢索結果 DTO 轉換為清單唯讀投影視圖。
     *
     * @param searched 正則規則檢索結果 DTO
     * @return 正則規則清單投影視圖
     */
    public PatternRuleSearchedView toSearchedView(PatternRuleSearchedResult searched) {
        Objects.requireNonNull(searched, "searched must not be null");
        List<PatternRuleGottenView> views = searched.items().stream()
                .map(this::toView)
                .toList();
        return new PatternRuleSearchedView(views, searched.totalCount());
    }

    /**
     * 將已註冊驗證器描述清單轉換為唯讀清單投影視圖。
     *
     * @param validators 已註冊驗證器 DTO 清單
     * @return 驗證器清單投影視圖
     */
    public PatternValidatorSearchedView toValidatorSearchedView(List<PatternValidatorGottenResult> validators) {
        Objects.requireNonNull(validators, "validators must not be null");
        List<PatternValidatorGottenView> views = validators.stream()
                .map(v -> new PatternValidatorGottenView(
                        v.code(),
                        v.description(),
                        v.configSchema() == null ? Map.of() : Map.copyOf(v.configSchema())
                ))
                .toList();
        return new PatternValidatorSearchedView(views, views.size());
    }
}
