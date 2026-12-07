package com.dlp.application.port.in;

import com.dlp.application.shared.command.DeleteEdmFingerprintCommand;

/**
 * 刪除自訂 EDM 指紋條目入站埠（Inbound Port / UseCase）。
 */
public interface DeleteEdmFingerprintUseCase {

    /**
     * 刪除自訂 EDM 指紋條目並立即熱重載線上快照（系統預載種子條目禁止硬刪除）。
     *
     * @param command 刪除指紋命令物件
     */
    void execute(DeleteEdmFingerprintCommand command);
}
