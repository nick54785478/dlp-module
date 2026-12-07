package com.dlp.application.port.out;

import com.dlp.application.shared.dto.EdmFingerprintGottenResult;
import java.util.List;

/**
 * EDM {@code BloomFilter} 線上快照無鎖熱重載出站埠（Outbound Port）。
 * <p>
 * 當 EDM 指紋庫發生新增、批次匯入、啟停切換或刪除時，由應用層透過本埠觸發底層引擎
 * 以最新啟用指紋集合於背景重建不可變快照並無鎖原子切換，免重啟即刻生效。
 */
public interface EdmFingerprintReloaderPort {

    /**
     * 以最新啟用中之 EDM 指紋清單熱重載線上比對引擎快照。
     *
     * @param activeFingerprints 資料庫中所有啟用中之 EDM 指紋 DTO 清單
     */
    void reload(List<EdmFingerprintGottenResult> activeFingerprints);
}
