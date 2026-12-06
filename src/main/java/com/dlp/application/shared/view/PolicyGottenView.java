package com.dlp.application.shared.view;

import com.dlp.application.shared.vo.DispositionAction;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.SensitivityType;
import java.time.Instant;
import java.util.Set;

/**
 * 單一防護策略讀取投影視圖（Projection / Pure Data Carrier）。
 * <p>
 * 作為 {@code GetPolicyUseCase} 回傳給表現層或呼叫端的純資料投影載體，
 * 轉換職責由 {@code com.dlp.application.assembler} 套件負責。
 *
 * @param policyId       策略識別碼字串
 * @param name           策略名稱
 * @param description    策略說明
 * @param enabled        是否啟用
 * @param enabledTypes   啟用偵測的機敏資料分類集合
 * @param auditThreshold 告警閾值
 * @param maskThreshold  遮罩／加密閾值
 * @param blockThreshold 阻斷閾值
 * @param defaultAction  預設處置動作
 * @param maskingMode    不可逆遮罩模式
 * @param updatedAt      最後更新時間
 */
public record PolicyGottenView(
        String policyId,
        String name,
        String description,
        boolean enabled,
        Set<SensitivityType> enabledTypes,
        double auditThreshold,
        double maskThreshold,
        double blockThreshold,
        DispositionAction defaultAction,
        MaskingMode maskingMode,
        Instant updatedAt
) {
}
