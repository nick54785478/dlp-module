package com.dlp.application.port.in;

import com.dlp.application.shared.command.ImportEdmFingerprintCommand;
import com.dlp.application.shared.dto.EdmFingerprintBatchGottenResult;

/**
 * 批次匯入企業精準名單（EDM）指紋入站埠（Inbound Port / UseCase）。
 */
public interface ImportEdmFingerprintUseCase {

    /**
     * 批次寫入多筆 EDM 指紋（支援跳過重複或嚴格衝突檢核），整批落盤後觸發單次無鎖熱重載。
     *
     * @param command 批次匯入命令物件
     * @return 批次匯入統計結果 DTO
     */
    EdmFingerprintBatchGottenResult execute(ImportEdmFingerprintCommand command);
}
