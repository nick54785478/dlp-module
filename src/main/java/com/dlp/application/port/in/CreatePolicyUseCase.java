package com.dlp.application.port.in;

import com.dlp.application.shared.command.CreatePolicyCommand;
import com.dlp.application.shared.dto.PolicyCreatedResult;

/**
 * 建立 DLP 防護策略入站埠（Inbound Port / Use Case）。
 * <p>
 * 定義新增防護策略之應用層合約，負責驗證規則與風險閾值合法性並持久化策略。
 */
public interface CreatePolicyUseCase {

    /**
     * 建立新的 DLP 防護策略。
     *
     * @param command 建立策略命令物件
     * @return 已建立之防護策略結果 DTO
     */
    PolicyCreatedResult execute(CreatePolicyCommand command);
}
