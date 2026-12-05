package com.dlp.infrastructure.engine.detection.edm;

import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.engine.detection.edm.EdmTokenizer.TokenCandidate;
import com.dlp.infrastructure.engine.shared.DetectionMatch;
import com.dlp.infrastructure.engine.shared.EdmIndexConfig;
import com.google.common.hash.BloomFilter;
import com.google.common.hash.Funnels;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * L1 企業精準名單比對核心引擎（Guava {@link BloomFilter} + Salted SHA-256 雙階段查詢）。
 * <p>
 * <strong>核心架構特性</strong>：
 * <ol>
 *   <li><strong>零明文儲存</strong>：僅保留 Salted SHA-256 不可逆雜湊指紋，記憶體中絕不留存客戶或員工明文名單。</li>
 *   <li><strong>雙階段防假陽性</strong>：第一道以 Guava {@code BloomFilter} 於百奈秒內過濾 99.9% 無關詞彙；
 *       第二道選配 {@code exactHashes} 集合確認，將假陽性率壓至 {@code 0%}。</li>
 *   <li><strong>無鎖原子熱重載</strong>：以 {@link AtomicReference} 持有不可變 {@link EdmSnapshot}，
 *       高併發掃描零鎖競爭，並支援隨時透過 {@link #reload(Collection, Collection)} 原子切換名單快照。</li>
 *   <li><strong>純偵測職責（方案 A 解耦）</strong>：僅輸出純粹 {@link DetectionMatch}，不依賴遮罩引擎；
 *       零明文證據統一由 {@code infrastructure/adapter} 層組裝。</li>
 * </ol>
 */
public class BloomFilterEdmEngine {

    /**
     * 本偵測器識別名稱（寫入命中明細便於誤報與稽核歸因）
     */
    public static final String DETECTOR_NAME = "edm-bloom-filter";

    /**
     * 不可變 EDM 索引與分詞設定
     */
    private final EdmIndexConfig config;

    /**
     * 執行期無鎖讀取之不可變指紋快照（支援原子熱重載）
     */
    private final AtomicReference<EdmSnapshot> snapshotRef;

    /**
     * 建立企業精準名單比對引擎並初始化指紋索引快照。
     *
     * @param config                EDM 索引、鹽值與分詞設定
     * @param prehashedFingerprints 來源端預先加鹽雜湊完成之 64 碼 SHA-256 指紋清單（可為空）
     * @param rawSeedValues         選配之開發／測試用明文條目（建置當下即刻轉雜湊，絕不保留明文參照）
     */
    public BloomFilterEdmEngine(
            EdmIndexConfig config,
            Collection<String> prehashedFingerprints,
            Collection<String> rawSeedValues
    ) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.snapshotRef = new AtomicReference<>(buildSnapshot(prehashedFingerprints, rawSeedValues));
    }

    /**
     * 以無鎖原子切換方式熱重建企業精準名單指紋索引快照。
     *
     * @param prehashedFingerprints 預先計算之 64 碼 Salted SHA-256 指紋集合（可為 {@code null} 或空）
     * @param rawSeedValues         選配之原始測試條目（立即轉為雜湊指紋後即丟棄明文）
     */
    public void reload(Collection<String> prehashedFingerprints, Collection<String> rawSeedValues) {
        snapshotRef.set(buildSnapshot(prehashedFingerprints, rawSeedValues));
    }

    /**
     * 掃描純文字內容並回傳所有命中企業精準名單之純命中結果（已排除重疊區間，保留最長命中）。
     *
     * @param content 待掃描純文字內容
     * @return 精準名單純命中結果清單
     */
    public List<DetectionMatch> scan(String content) {
        EdmSnapshot snapshot = snapshotRef.get();
        // 步驟 1：引擎停用、名單尚未載入或待檢內容為空時直接短路回傳
        if (!config.enabled() || snapshot.recordCount() == 0 || content == null || content.isEmpty()) {
            return List.of();
        }

        // 步驟 2：依設定進行智慧分詞（英數識別碼、空白分隔數字組與選配 CJK N-gram）
        List<TokenCandidate> candidates = EdmTokenizer.tokenize(content, config);
        if (candidates.isEmpty()) {
            return List.of();
        }

        // 步驟 3：逐一執行統一正規化 → Salted SHA-256 → 雙階段查詢（BloomFilter + 選配 Exact Set）
        List<TokenCandidate> matchedCandidates = new ArrayList<>();
        for (TokenCandidate candidate : candidates) {
            String hash = EdmTokenNormalizer.fingerprintRaw(
                    candidate.rawText(),
                    config.salt(),
                    config.stripSeparators()
            );
            if (!hash.isEmpty() && snapshot.containsFingerprint(hash)) {
                matchedCandidates.add(candidate);
            }
        }
        if (matchedCandidates.isEmpty()) {
            return List.of();
        }

        // 步驟 4：排除重疊區間（起點升冪、長度降冪優先）並轉換為純 DetectionMatch
        return selectNonOverlappingMatches(matchedCandidates);
    }

    /**
     * 取得目前索引快照中載入之不重複指紋筆數。
     *
     * @return 指紋總筆數
     */
    public int indexedRecordCount() {
        return snapshotRef.get().recordCount();
    }

    /**
     * 建構不可變指紋快照：將預先雜湊指紋與選配測試條目統一寫入 BloomFilter 與選配 Exact Set。
     *
     * @param prehashedFingerprints 外部預先加鹽雜湊完成之 64 碼 SHA-256 指紋清單（可為 {@code null}）
     * @param rawSeedValues         開發／驗收用測試條目清單（可為 {@code null}；即刻轉雜湊後不留明文）
     * @return 不可變 EDM 指紋查詢快照
     */
    private EdmSnapshot buildSnapshot(
            Collection<String> prehashedFingerprints,
            Collection<String> rawSeedValues
    ) {
        Set<String> allFingerprints = new HashSet<>();
        collectPrehashedFingerprints(prehashedFingerprints, allFingerprints);
        collectSeedFingerprints(rawSeedValues, allFingerprints);

        // 容量保護檢核：取預期筆數與實際不重複指紋數之較大值（至少為 1），避免實際名單超出預期造成 BloomFilter 誤判率惡化
        long capacity = Math.max(config.expectedInsertions(), Math.max(1L, allFingerprints.size()));
        BloomFilter<CharSequence> bloomFilter = BloomFilter.create(
                Funnels.stringFunnel(StandardCharsets.UTF_8),
                capacity,
                config.fpp()
        );
        allFingerprints.forEach(bloomFilter::put);

        // 精準確認檢核開關：啟用時以不可變 Set.copyOf 保存完整指紋，將最終假陽性率壓至 0%
        Set<String> exactHashes = config.exactConfirmationEnabled() ? Set.copyOf(allFingerprints) : null;
        return new EdmSnapshot(bloomFilter, exactHashes, allFingerprints.size());
    }

    /**
     * 檢核並收集外部預先計算之 Salted SHA-256 指紋（略過空白條目，非空白者強制通過 64 碼十六進位格式檢核）。
     *
     * @param prehashedFingerprints 外部預先雜湊指紋來源集合
     * @param target                累積不重複指紋之目標集合
     */
    private void collectPrehashedFingerprints(Collection<String> prehashedFingerprints, Set<String> target) {
        if (prehashedFingerprints == null || prehashedFingerprints.isEmpty()) {
            return;
        }
        for (String prehashed : prehashedFingerprints) {
            if (prehashed != null && !prehashed.isBlank()) {
                target.add(EdmTokenNormalizer.normalizePrehashedFingerprint(prehashed));
            }
        }
    }

    /**
     * 檢核並雜湊收集開發／驗收用測試條目（即刻執行統一正規化與 Salted SHA-256 轉換，記憶體不留明文）。
     *
     * @param rawSeedValues 原始測試條目來源集合
     * @param target        累積不重複指紋之目標集合
     */
    private void collectSeedFingerprints(Collection<String> rawSeedValues, Set<String> target) {
        if (rawSeedValues == null || rawSeedValues.isEmpty()) {
            return;
        }
        for (String raw : rawSeedValues) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String fingerprint = EdmTokenNormalizer.fingerprintRaw(
                    raw,
                    config.salt(),
                    config.stripSeparators()
            );
            if (!fingerprint.isEmpty()) {
                target.add(fingerprint);
            }
        }
    }

    /**
     * 對命中候選進行去重與最長優先過濾，避免同一字元區間（如空白分隔卡號或 CJK N-gram 重疊子詞）重複回報多筆命中。
     * <p>
     * 排序規則：依 {@code startIndex} 升冪排列，若起點相同則依 {@code endIndex} 降冪排列（最長命中優先保留）。
     *
     * @param matchedCandidates 通過雙階段指紋查詢之所有原始命中候選清單
     * @return 互不重疊且以最長區間優先之純 {@link DetectionMatch} 清單
     */
    private List<DetectionMatch> selectNonOverlappingMatches(List<TokenCandidate> matchedCandidates) {
        // 步驟 1：排序為「起點升冪、同起點時終點降冪（較長區間排前）」
        List<TokenCandidate> sorted = new ArrayList<>(matchedCandidates);
        sorted.sort(Comparator.comparingInt((TokenCandidate c) -> c.span().startIndex())
                .thenComparing(Comparator.comparingInt((TokenCandidate c) -> c.span().endIndex()).reversed()));

        // 步驟 2：貪婪挑選互不重疊之區間，並統一賦予 config.matchScore() 信心分數
        List<DetectionMatch> results = new ArrayList<>();
        int lastEnd = -1;
        ConfidenceScore score = new ConfidenceScore(config.matchScore());
        for (TokenCandidate candidate : sorted) {
            TextSpan span = candidate.span();
            if (span.startIndex() < lastEnd) {
                // 略過被前序較長命中重疊涵蓋的子區間
                continue;
            }
            results.add(new DetectionMatch(
                    SensitivityType.EXACT_DATA_MATCH,
                    span,
                    score,
                    DETECTOR_NAME
            ));
            lastEnd = span.endIndex();
        }
        return results;
    }

    /**
     * 單一版本的不可變 EDM 指紋查詢快照（供 {@link AtomicReference} 無鎖讀取與原子切換）。
     *
     * @param bloomFilter Guava BloomFilter（第一道極速過濾，絕無假陰性）
     * @param exactHashes 選配之不可變雜湊確認集合（啟用精準確認模式時非 {@code null}，可達 0% 假陽性）
     * @param recordCount 本快照包含之不重複指紋總筆數
     */
    private record EdmSnapshot(
            BloomFilter<CharSequence> bloomFilter,
            Set<String> exactHashes,
            int recordCount
    ) {
        /**
         * 執行雙階段指紋查詢：先經 BloomFilter 百奈秒級初篩，再視開關進入精準雜湊集合二次確認。
         *
         * @param fingerprint 64 碼小寫 Salted SHA-256 指紋
         * @return {@code true} 表示該指紋命中企業精準名單
         */
        private boolean containsFingerprint(String fingerprint) {
            // 第一道：BloomFilter 回傳 false 代表 100% 不在名單中，直接淘汰
            if (!bloomFilter.mightContain(fingerprint)) {
                return false;
            }
            // 第二道：若啟用 exactHashes 則做精準集合比對（0% 假陽性）；未啟用時採純 BloomFilter 結果
            return exactHashes == null || exactHashes.contains(fingerprint);
        }
    }
}
