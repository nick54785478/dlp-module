package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.DictionaryDetectorPort;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.infrastructure.engine.detection.dictionary.AhoCorasickDictionaryEngine;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * L1 敏感詞典偵測出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link DictionaryDetectorPort}，委派 {@link AhoCorasickDictionaryEngine} 執行
 * Aho-Corasick 多關鍵字線性掃描，自動覆蓋 {@code DlpOptionalPortConfig} 中的 No-op 預設實作。
 */
@Component
public class DictionaryDetectorAdapter implements DictionaryDetectorPort {

    private final AhoCorasickDictionaryEngine dictionaryEngine;

    /**
     * 建立敏感詞典偵測出站適配器。
     *
     * @param dictionaryEngine 底層 Aho-Corasick 敏感詞典引擎
     */
    public DictionaryDetectorAdapter(AhoCorasickDictionaryEngine dictionaryEngine) {
        this.dictionaryEngine = Objects.requireNonNull(dictionaryEngine, "dictionaryEngine must not be null");
    }

    /**
     * 執行敏感詞典多關鍵字掃描。
     *
     * @param content 待掃描純文字內容
     * @return 詞典命中明細清單
     */
    @Override
    public List<DetectionFindingGottenResult> detect(String content) {
        return dictionaryEngine.scan(content);
    }
}
