package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.ExactDataMatcherPort;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.infrastructure.engine.detection.edm.BloomFilterEdmEngine;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * L1 企業精準名單比對（EDM）出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link ExactDataMatcherPort}，協調 {@link BloomFilterEdmEngine} 執行零明文加鹽雜湊比對，
 * 並於適配層統一透過 {@link DataMaskingEngine} 組裝零明文證據片段；自動覆蓋
 * {@code DlpOptionalPortConfig} 中的 No-op 預設實作。
 */
@Component
public class ExactDataMatcherAdapter implements ExactDataMatcherPort {

    private final BloomFilterEdmEngine edmEngine;
    private final DataMaskingEngine dataMaskingEngine;

    /**
     * 建立企業精準名單比對出站適配器。
     *
     * @param edmEngine         底層 Guava BloomFilter EDM 引擎
     * @param dataMaskingEngine 無金鑰不可逆遮罩引擎（用於產出零明文證據片段）
     */
    public ExactDataMatcherAdapter(
            BloomFilterEdmEngine edmEngine,
            DataMaskingEngine dataMaskingEngine
    ) {
        this.edmEngine = Objects.requireNonNull(edmEngine, "edmEngine must not be null");
        this.dataMaskingEngine = Objects.requireNonNull(dataMaskingEngine, "dataMaskingEngine must not be null");
    }

    /**
     * 執行企業精準名單雜湊比對並組裝零明文命中明細。
     *
     * @param content 待掃描純文字內容
     * @return 附帶去敏證據片段之精準名單命中明細清單
     */
    @Override
    public List<DetectionFindingGottenResult> detect(String content) {
        List<DetectionMatch> matches = edmEngine.scan(content);
        return DetectionFindingAssembler.toFindings(content, matches, dataMaskingEngine);
    }
}
