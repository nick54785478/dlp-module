package com.dlp.application.port.in;

import com.dlp.application.shared.command.UpdatePolicyCommand;
import com.dlp.application.shared.dto.PolicyUpdatedResult;

/**
 * 更新 DLP 防護策略入站埠（Inbound Port / Use Case）。
 * <p>
 * 定義異動既有防護策略之應用層合約，負責載入既有策略設定並執行驗證與更新。
 */
public interface UpdatePolicyUseCase {

    /**
     * 更新既有的 DLP 防護策略。
     *
     * @param command 更新策略命令物件
     * @return 更新後之防護策略結果 DTO
     */
    PolicyUpdatedResult execute(UpdatePolicyCommand command);
}
