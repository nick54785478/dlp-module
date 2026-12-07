package com.dlp.application.port.out;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.dto.PolicyRuleOverrideGottenResult;
import com.dlp.application.shared.vo.SensitivityType;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * L1 結構化規則、演算法校驗與上下文加權偵測出站埠（Outbound Port）。
 * <p>
 * 對應設計文件中的 L1 快速偵測層（由 Google RE2/J 引擎搭配檢核碼驗證、
 * Shannon Entropy 資訊熵與上下文視窗加權之適配器實作），負責毫秒級辨識台灣個資、
 * 企業統一編號、信用卡號與開發憑證等結構化機敏資料，並支援套用策略級三段評分與上下文關鍵字覆寫。
 */
public interface PatternDetectorPort {

    /**
     * 針對指定文本執行規則比對、演算法校驗與上下文評分偵測（沿用全域預設分數與關鍵字）。
     *
     * @param content      待掃描純文字內容
     * @param enabledTypes 本次掃描啟用的機敏資料分類集合
     * @return 偵測到的機敏資料命中結果清單
     */
    default List<DetectionFindingGottenResult> detect(String content, Set<SensitivityType> enabledTypes) {
        return detect(content, enabledTypes, Map.of());
    }

    /**
     * 針對指定文本執行規則比對、演算法校驗與上下文評分偵測，並套用指定策略之規則覆寫設定。
     * <p>
     * 覆寫優先序為「策略覆寫優先，未覆寫則回退全域 {@code dlp_pattern_rule} 預設」：
     * <ul>
     *   <li>若 {@code policyOverrides} 中指定分類為 {@code enabled = false}，則於本次掃描略過該分類。</li>
     *   <li>若 {@code enabled = true}，則以覆寫值取代三段計分權重；覆寫關鍵字清單非空時取代全域關鍵字，
     *       為空清單時沿用全域規則預設關鍵字。</li>
     * </ul>
     *
     * @param content         待掃描純文字內容
     * @param enabledTypes    本次掃描啟用的機敏資料分類集合
     * @param policyOverrides 本次套用策略之細粒度分數與關鍵字覆寫對照表（可為空 Map）
     * @return 偵測到的機敏資料命中結果清單
     */
    List<DetectionFindingGottenResult> detect(
            String content,
            Set<SensitivityType> enabledTypes,
            Map<SensitivityType, PolicyRuleOverrideGottenResult> policyOverrides
    );
}
