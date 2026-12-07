package com.dlp.application.port.out;

import com.dlp.application.shared.dto.DictionaryKeywordGottenResult;
import java.util.List;

/**
 * 敏感詞典 Aho-Corasick 自動機無鎖熱重載出站埠（Outbound Port）。
 * <p>
 * 寫入、修改或刪除敏感詞彙後由應用層呼叫此埠，由基礎設施層於背景重建不可變 {@code Trie} 與權重對照表，
 * 並以 {@code AtomicReference} 原子切換線上掃描快照，達成零停機免重啟生效。
 */
public interface DictionaryKeywordReloaderPort {

    /**
     * 以最新啟用中之敏感詞彙清單重建並原子熱切換 Aho-Corasick 自動機快照。
     *
     * @param activeKeywords 目前資料庫中所有啟用中之敏感詞彙 DTO 清單
     */
    void reload(List<DictionaryKeywordGottenResult> activeKeywords);
}
