package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.DictionaryKeywordReloaderPort;
import com.dlp.application.shared.dto.DictionaryKeywordGottenResult;
import com.dlp.infrastructure.engine.detection.dictionary.AhoCorasickDictionaryEngine;
import com.dlp.infrastructure.engine.detection.dictionary.model.DictionaryKeywordSpec;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 敏感詞典 Aho-Corasick 自動機無鎖熱重載出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link DictionaryKeywordReloaderPort}，將應用層啟用中之敏感詞彙 DTO 清單轉換為
 * 引擎規格 {@link DictionaryKeywordSpec}，並委派 {@link AhoCorasickDictionaryEngine#reload(List)}
 * 於背景重建前綴樹後無鎖原子熱切換線上快照。
 */
@Component
public class DictionaryKeywordReloaderAdapter implements DictionaryKeywordReloaderPort {

    private final AhoCorasickDictionaryEngine dictionaryEngine;

    /**
     * 建立敏感詞典熱重載適配器。
     *
     * @param dictionaryEngine 底層 Aho-Corasick 敏感詞典偵測引擎
     */
    public DictionaryKeywordReloaderAdapter(AhoCorasickDictionaryEngine dictionaryEngine) {
        this.dictionaryEngine = Objects.requireNonNull(dictionaryEngine, "dictionaryEngine must not be null");
    }

    /**
     * 將最新啟用中之敏感詞彙清單轉換為引擎規格並熱重載線上自動機快照。
     *
     * @param activeKeywords 資料庫中所有啟用中之敏感詞彙 DTO 清單
     */
    @Override
    public void reload(List<DictionaryKeywordGottenResult> activeKeywords) {
        List<DictionaryKeywordSpec> specs = activeKeywords == null
                ? List.of()
                : activeKeywords.stream()
                        .filter(Objects::nonNull)
                        .map(item -> new DictionaryKeywordSpec(item.keyword(), item.confidenceScore()))
                        .toList();
        dictionaryEngine.reload(specs);
    }
}
