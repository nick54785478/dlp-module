package com.dlp.application.port.in;

import com.dlp.application.shared.command.InspectDocumentCommand;
import com.dlp.application.shared.dto.DocumentInspectedResult;

/**
 * 文件檔案機敏資料掃描入站埠（Inbound Port / Use Case）。
 * <p>
 * 定義本 DLP 技術模組對外開放的檔案掃描業務合約，負責透過內容擷取埠辨識真實檔案格式、
 * 抽取文件或壓縮檔內文字內容，並串接分層機敏資料偵測與處置流程。
 */
public interface InspectDocumentUseCase {

    /**
     * 執行文件檔案內容擷取與機敏資料掃描。
     *
     * @param command 文件掃描命令，包含檔案原始位元組、檔名、管道與策略識別資訊
     * @return 掃描檢查結果 DTO，包含真實 MIME 類型、最終處置動作與命中明細
     */
    DocumentInspectedResult execute(InspectDocumentCommand command);
}
