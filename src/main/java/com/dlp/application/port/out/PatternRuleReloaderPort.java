package com.dlp.application.port.out;

import com.dlp.application.shared.dto.PatternRuleGottenResult;
import com.dlp.application.shared.dto.PatternValidatorGottenResult;
import java.util.List;
import java.util.Map;

/**
 * L1 正則偵測引擎預檢、驗證器探索與無鎖熱重載出站埠（Outbound Port）。
 * <p>
 * 遵循 {@code N + Ver + Port} 命名規範，隔離 Google RE2/J 編譯與開放式驗證器註冊表實作細節：
 * <ul>
 *   <li>寫入規則前驗證 RE2/J 語法合法性、驗證器代碼已註冊且 {@code validatorConfig} 符合其規格。</li>
 *   <li>異動後以無鎖 Copy-on-Write 原子熱切換線上掃描快照。</li>
 *   <li>動態回傳所有已註冊驗證器清單（含宿主專案透過 Spring DI 掛載之外掛驗證器）。</li>
 * </ul>
 */
public interface PatternRuleReloaderPort {

    /**
     * 預檢正則語法（RE2/J）、驗證器代碼是否存在及其動態設定參數是否合法。
     *
     * @param regexPattern    待預檢之 RE2/J 正則表達式
     * @param validatorType   開放式驗證器代碼
     * @param validatorConfig 驗證器參數設定映射
     * @throws IllegalArgumentException 當正則語法不合法、查無驗證器代碼或參數不符合規格時拋出
     */
    void validateRuleDefinition(
            String regexPattern,
            String validatorType,
            Map<String, Object> validatorConfig
    );

    /**
     * 依據最新啟用之正則規則清單重建預編譯快照，並以無鎖原子方式熱切換生效。
     *
     * @param enabledRules 最新所有啟用中的正則規則清單
     */
    void reload(List<PatternRuleGottenResult> enabledRules);

    /**
     * 查詢目前系統註冊表中所有可用的開放式驗證器清單。
     *
     * @return 已註冊之驗證器描述 DTO 清單
     */
    List<PatternValidatorGottenResult> listAvailableValidators();
}
