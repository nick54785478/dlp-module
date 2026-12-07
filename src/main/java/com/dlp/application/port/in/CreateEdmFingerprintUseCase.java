package com.dlp.application.port.in;

import com.dlp.application.shared.command.CreateEdmFingerprintCommand;
import com.dlp.application.shared.dto.EdmFingerprintCreatedResult;

/**
 * 新增單筆企業精準名單（EDM）指紋入站埠（Inbound Port / UseCase）。
 */
public interface CreateEdmFingerprintUseCase {

    /**
     * 新增一筆 EDM 指紋（嚴守零明文落盤）並立即觸發無鎖 {@code BloomFilter} 熱重載。
     *
     * @param command 新增指紋命令物件
     * @return 建立完成之指紋 DTO（不含明文）
     */
    EdmFingerprintCreatedResult execute(CreateEdmFingerprintCommand command);
}
