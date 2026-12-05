package com.dlp.infrastructure.engine.detection.pattern.validator;

import java.util.Map;
import java.util.function.Predicate;

/**
 * L1 正則規則第二段確定性演算法驗證器策略介面（Open-Closed SPI）。
 * <p>
 * 遵循開閉原則（OCP）與 Function Configurable 設計：
 * <ul>
 *   <li>本介面為純 Java 策略契約，系統內建之參數化通用驗證器（如 {@code WEIGHTED_MODULO}、
 *       {@code SHANNON_ENTROPY}、{@code MOD97_IBAN}、{@code CIDR_MATCH}、{@code LUHN}）與台灣在地檢核器皆實作本介面。</li>
 *   <li>宿主專案或第三方外掛只需註冊一個實作本介面之 Spring Bean（{@code @Component}），
 *       {@code PatternValidatorRegistry} 即會自動收攏並透過管理 API 動態曝光，完全不需修改模組核心原始碼。</li>
 * </ul>
 */
public interface PatternValidatorStrategy {

    /**
     * 取得此驗證器的唯一開放代碼（建議全大寫底線格式，如 {@code WEIGHTED_MODULO}）。
     *
     * @return 唯一驗證器代碼
     */
    String code();

    /**
     * 取得此驗證器的業務用途與演算法說明（供管理端動態查詢顯示）。
     *
     * @return 驗證器說明文字
     */
    String description();

    /**
     * 取得此驗證器支援之 {@code validatorConfig} 參數結構說明（鍵名 → 型別與用法說明）。
     *
     * @return 參數結構說明映射（無須參數時回傳空 Map）
     */
    default Map<String, String> configSchema() {
        return Map.of();
    }

    /**
     * 於規則寫入／熱重載前執行 Fail-Fast 參數檢核。
     *
     * @param config 規則傳入之動態參數設定（可能為 {@code null} 或空 Map）
     * @throws IllegalArgumentException 當必填參數缺失、型別錯誤或數值越界時拋出
     */
    default void validateConfig(Map<String, Object> config) {
        // 預設無額外參數需求
    }

    /**
     * 依據規則設定建構執行期高速校驗函式（建議於此階段預解析設定以降低掃描期負擔）。
     *
     * @param config 規則傳入之動態參數設定
     * @return 接收命中字串並回傳是否通過校驗之 {@link Predicate}
     */
    Predicate<String> create(Map<String, Object> config);
}
