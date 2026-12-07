package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.EdmFingerprintReloaderPort;
import com.dlp.application.shared.dto.EdmFingerprintGottenResult;
import com.dlp.infrastructure.engine.detection.edm.BloomFilterEdmEngine;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * EDM {@code BloomFilter} 線上快照無鎖熱重載出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link EdmFingerprintReloaderPort}，僅將啟用中之 64 碼 Salted SHA-256 指紋清單傳遞至
 * {@link BloomFilterEdmEngine#reload(java.util.Collection, java.util.Collection)}，
 * 於背景重建不可變快照並無鎖原子切換，全程零明文接觸。
 */
@Component
public class EdmFingerprintReloaderAdapter implements EdmFingerprintReloaderPort {

    private static final Logger log = LoggerFactory.getLogger(EdmFingerprintReloaderAdapter.class);

    private final BloomFilterEdmEngine edmEngine;

    /**
     * 建立 EDM 熱重載適配器。
     *
     * @param edmEngine 底層 Guava BloomFilter EDM 偵測引擎
     */
    public EdmFingerprintReloaderAdapter(BloomFilterEdmEngine edmEngine) {
        this.edmEngine = Objects.requireNonNull(edmEngine, "edmEngine must not be null");
    }

    /**
     * 將最新啟用中之 EDM 指紋清單熱重載至線上比對引擎快照。
     *
     * @param activeFingerprints 資料庫中所有啟用中之 EDM 指紋 DTO 清單
     */
    @Override
    public void reload(List<EdmFingerprintGottenResult> activeFingerprints) {
        List<String> hashes = activeFingerprints == null
                ? List.of()
                : activeFingerprints.stream()
                        .filter(Objects::nonNull)
                        .map(EdmFingerprintGottenResult::fingerprintHash)
                        .toList();
        edmEngine.reload(hashes, List.of());
        log.info("[DLP-EDM] Reloaded BloomFilterEdmEngine snapshot: activeFingerprints={}", edmEngine.indexedRecordCount());
    }
}
