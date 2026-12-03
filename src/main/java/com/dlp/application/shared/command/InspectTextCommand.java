package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.PolicyId;

/**
 * 純文字機敏資料掃描命令物件（Command）。
 * <p>
 * 封裝呼叫端執行純文字或結構化文字 DLP 掃描所需的必要參數，傳遞至 {@code InspectTextUseCase}。
 *
 * @param policyId        套用的防護策略識別碼（若為 null 則採用預設策略）
 * @param channel         資料輸入管道（如 TEXT、API_PAYLOAD、AI_PROMPT）
 * @param content         待掃描之原始文字內容
 * @param enableL2AiCheck 是否允許在必要時啟用 L2 本地 AI（NER／語意）進階辨識
 * @param traceId         外部請求追蹤識別碼，供去敏稽核紀錄關聯使用
 */
public record InspectTextCommand(
        PolicyId policyId,
        ContentChannel channel,
        String content,
        boolean enableL2AiCheck,
        String traceId
) {
}
