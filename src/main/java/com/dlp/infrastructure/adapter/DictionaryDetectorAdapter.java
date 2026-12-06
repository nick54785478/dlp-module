package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.DictionaryDetectorPort;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.infrastructure.engine.detection.dictionary.AhoCorasickDictionaryEngine;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import com.dlp.infrastructure.engine.detection.model.DetectionMatch;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * L1 敏感詞典偵測出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link DictionaryDetectorPort}，協調 {@link AhoCorasickDictionaryEngine} 執行純詞典掃描，
 * 並於適配層統一透過 {@link DataMaskingEngine} 產出零明文證據片段；自動覆蓋
 * {@code DlpOptionalPortConfig} 中的 No-op 預設實作。
 */
@Component
public class DictionaryDetectorAdapter implements DictionaryDetectorPort {

    private final AhoCorasickDictionaryEngine dictionaryEngine;
    private final DataMaskingEngine dataMaskingEngine;

    /**
     * 建立敏感詞典偵測出站適配器。
     *
     * @param dictionaryEngine  底層 Aho-Corasick 敏感詞典引擎
     * @param dataMaskingEngine 無金鑰不可逆遮罩引擎（用於產出零明文證據片段）
     */
    public DictionaryDetectorAdapter(
            AhoCorasickDictionaryEngine dictionaryEngine,
            DataMaskingEngine dataMaskingEngine
    ) {
        this.dictionaryEngine = Objects.requireNonNull(dictionaryEngine, "dictionaryEngine must not be null");
        this.dataMaskingEngine = Objects.requireNonNull(dataMaskingEngine, "dataMaskingEngine must not be null");
    }

    /**
     * 執行敏感詞典多關鍵字掃描並組裝零明文命中明細。
     *
     * @param content 待掃描純文字內容
     * @return 附帶去敏證據片段之詞典命中明細清單
     */
    @Override
    public List<DetectionFindingGottenResult> detect(String content) {
        List<DetectionMatch> matches = dictionaryEngine.scan(content);
        return DetectionFindingAssembler.toFindings(content, matches, dataMaskingEngine);
    }
}
