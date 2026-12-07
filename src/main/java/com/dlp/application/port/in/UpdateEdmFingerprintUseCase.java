package com.dlp.application.port.in;

import com.dlp.application.shared.command.UpdateEdmFingerprintCommand;
import com.dlp.application.shared.dto.EdmFingerprintUpdatedResult;

/**
 * 更新既有 EDM 指紋中繼資料與啟停狀態入站埠（Inbound Port / UseCase）。
 */
public interface UpdateEdmFingerprintUseCase {

    /**
     * 更新既有 EDM 指紋之資料集分類、外部識別鍵、去敏提示、備註或啟停狀態並立即熱重載。
     *
     * @param command 更新指紋命令物件
     * @return 更新完成之指紋 DTO
     */
    EdmFingerprintUpdatedResult execute(UpdateEdmFingerprintCommand command);
}
