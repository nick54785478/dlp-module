package com.dlp.application.port.in;

import com.dlp.application.shared.command.UpdatePatternRuleCommand;
import com.dlp.application.shared.dto.PatternRuleUpdatedResult;

/**
 * 更新既有 L1 正則偵測規則入站埠（Inbound Port / UseCase）。
 * <p>
 * 支援修改內建與自訂規則的啟停狀態、正則樣式、驗證器設定、三段評分與上下文關鍵字，
 * 異動完成後即時觸發引擎快照無鎖熱重載。
 */
public interface UpdatePatternRuleUseCase {

    /**
     * 更新既有正則偵測規則並即時刷新掃描引擎快照。
     *
     * @param command 更新正則規則命令物件
     * @return 更新完成之正則規則 DTO
     */
    PatternRuleUpdatedResult execute(UpdatePatternRuleCommand command);
}
