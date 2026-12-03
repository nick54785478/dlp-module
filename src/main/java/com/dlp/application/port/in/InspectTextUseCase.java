package com.dlp.application.port.in;

import com.dlp.application.shared.command.InspectTextCommand;
import com.dlp.application.shared.dto.InspectionGottenResult;

/**
 * 純文字機敏資料掃描入站埠（Inbound Port / Use Case）。
 * <p>
 * 定義本 DLP 技術模組對外開放的純文字掃描業務合約，負責協調分層偵測（L1 規則、詞典、EDM
 * 及選配 L2 本地 AI）、三段式評分、策略判定、處置動作與去敏稽核紀錄。
 */
public interface InspectTextUseCase {

    /**
     * 執行純文字機敏資料掃描與處置。
     *
     * @param command 純文字掃描命令，包含待掃描文本、管道與策略識別資訊
     * @return 掃描檢查結果 DTO，包含最終處置動作、命中明細與處置後文字
     */
    InspectionGottenResult execute(InspectTextCommand command);
}
