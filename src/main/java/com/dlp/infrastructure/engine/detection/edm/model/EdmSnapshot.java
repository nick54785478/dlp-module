package com.dlp.infrastructure.engine.detection.edm.model;

import com.google.common.hash.BloomFilter;
import java.util.Objects;
import java.util.Set;

/**
 * 單一版本的不可變 EDM 指紋查詢快照（供 {@code AtomicReference} 無鎖讀取與原子熱重載切換）。
 * <p>
 * 結合 Guava {@link BloomFilter} 之百奈秒級初篩與選配不可變 {@code exactHashes} 集合二次精準確認，
 * 同時兼顧高併發掃描吞吐與 0% 假陽性保證。
 *
 * @param bloomFilter Guava BloomFilter（第一道極速過濾，絕無假陰性）
 * @param exactHashes 選配之不可變雜湊確認集合（啟用精準確認模式時非 {@code null}，可達 0% 假陽性）
 * @param recordCount 本快照包含之不重複指紋總筆數
 */
public record EdmSnapshot(
        BloomFilter<CharSequence> bloomFilter,
        Set<String> exactHashes,
        int recordCount
) {

    /**
     * 驗證快照必要欄位不可為 {@code null} 且筆數為非負整數。
     */
    public EdmSnapshot {
        Objects.requireNonNull(bloomFilter, "bloomFilter must not be null");
        if (recordCount < 0) {
            throw new IllegalArgumentException("recordCount must be >= 0");
        }
    }

    /**
     * 執行雙階段指紋查詢：先經 BloomFilter 百奈秒級初篩，再視開關進入精準雜湊集合二次確認。
     *
     * @param fingerprint 64 碼小寫 Salted SHA-256 指紋
     * @return {@code true} 表示該指紋命中企業精準名單
     */
    public boolean containsFingerprint(String fingerprint) {
        // 第一道：BloomFilter 回傳 false 代表 100% 不在名單中，直接淘汰
        if (!bloomFilter.mightContain(fingerprint)) {
            return false;
        }
        // 第二道：若啟用 exactHashes 則做精準集合比對（0% 假陽性）；未啟用時採純 BloomFilter 結果
        return exactHashes == null || exactHashes.contains(fingerprint);
    }
}
