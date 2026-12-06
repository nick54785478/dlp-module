package com.dlp.application.port.in;

import com.dlp.application.shared.command.DeletePolicyRuleCommand;
import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.exception.PolicyRuleNotFoundException;

/**
 * 移除指定防護策略之單一機敏分類規則覆寫入站埠（Inbound Port / UseCase）。
 * <p>
 * 刪除覆寫設定後，該策略對此機敏大類將立即恢復沿用全域 {@code dlp_pattern_rule} 預設分數與關鍵字。
 */
public interface DeletePolicyRuleUseCase {

    /**
     * 刪除指定策略針對單一機敏大類的規則覆寫設定。
     *
     * @param command 刪除策略規則覆寫命令物件
     * @throws PolicyNotFoundException     當目標防護策略不存在時拋出
     * @throws PolicyRuleNotFoundException 當該策略下查無指定機敏大類之覆寫規則時拋出
     */
    void execute(DeletePolicyRuleCommand command);
}
