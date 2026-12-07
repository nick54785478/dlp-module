package com.dlp.application.port.in;

import com.dlp.application.shared.command.CreatePatternRuleCommand;
import com.dlp.application.shared.dto.PatternRuleCreatedResult;

/**
 * 建立自訂 L1 正則偵測規則入站埠（Inbound Port / UseCase）。
 * <p>
 * 負責於寫入前執行 Google RE2/J 正則語法預檢、參數與代碼唯一性檢核，
 * 完成持久化後立即觸發記憶體規則快照無鎖熱重載。
 */
public interface CreatePatternRuleUseCase {

    /**
     * 建立新的自訂 L1 正則偵測規則並即時生效。
     *
     * @param command 建立正則規則命令物件
     * @return 建立完成之正則規則 DTO
     */
    PatternRuleCreatedResult execute(CreatePatternRuleCommand command);
}
