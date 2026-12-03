package com.dlp.application.shared.command;

import com.dlp.application.shared.vo.ContentChannel;
import com.dlp.application.shared.vo.PolicyId;

/**
 * 文件檔案機敏資料掃描命令物件（Command）。
 * <p>
 * 封裝待掃描檔案的位元組內容與元資料，嚴格不依賴任何 Web 或 Multipart 技術物件，
 * 傳遞至 {@code InspectDocumentUseCase} 進行格式辨識、內容抽取與分層偵測。
 *
 * @param policyId        套用的防護策略識別碼（若為 null 則採用預設策略）
 * @param channel         資料輸入管道（通常為 DOCUMENT）
 * @param fileName        原始檔案名稱（僅作參考，實際格式由內容擷取埠依 Magic Bytes 判別）
 * @param rawContent      檔案原始位元組內容
 * @param enableL2AiCheck 是否允許在必要時啟用 L2 本地 AI 進階辨識
 * @param traceId         外部請求追蹤識別碼，供去敏稽核紀錄關聯使用
 */
public record InspectDocumentCommand(
        PolicyId policyId,
        ContentChannel channel,
        String fileName,
        byte[] rawContent,
        boolean enableL2AiCheck,
        String traceId
) {
}
