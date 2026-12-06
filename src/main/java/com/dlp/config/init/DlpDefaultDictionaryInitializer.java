package com.dlp.config.init;

import com.dlp.application.port.out.DictionaryKeywordReloaderPort;
import com.dlp.application.port.out.DictionaryKeywordRepositoryPort;
import com.dlp.config.properties.DlpDictionaryProperties;
import com.dlp.infrastructure.persistence.dictionary.entity.DictionaryKeywordEntity;
import com.dlp.infrastructure.persistence.dictionary.repository.DictionaryKeywordJpaRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 預設 L1 敏感詞典啟動初始化與熱載入器（Configuration Layer - Init）。
 * <p>
 * 於應用啟動時執行兩項任務：
 * <ol>
 *   <li>以冪等方式將 {@link DlpDictionaryProperties} 中配置的內建敏感關鍵字（預設 5 個一般敏感詞
 *       {@code 0.75} 與 5 個極機密詞 {@code 0.95}，含任意 YAML 擴充詞彙）寫入
 *       {@code dlp_dictionary_keyword}（標記 {@code builtIn = true}）；若資料庫已存在相同詞彙
 *       （不分大小寫）則不覆寫既有設定。</li>
 *   <li>自資料庫載入所有啟用中的詞彙（包含維運人員透過 API 新增的自訂專案代號與黑名單），
 *       呼叫 {@link DictionaryKeywordReloaderPort#reload(java.util.List)} 同步刷新線上
 *       Aho-Corasick 自動機快照。</li>
 * </ol>
 */
@Component
@Order(16)
public class DlpDefaultDictionaryInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DlpDefaultDictionaryInitializer.class);

    /** 預設內建詞彙所屬分類代碼 */
    public static final String DEFAULT_CATEGORY = "CLASSIFICATION";

    /** 已知內建詞彙之可讀固定主鍵對照表（鍵為小寫正規化詞彙） */
    private static final Map<String, String> BUILT_IN_READABLE_IDS = Map.ofEntries(
            Map.entry("僅供內部使用", "dict-internal-use-zh"),
            Map.entry("內部機密", "dict-internal-secret-zh"),
            Map.entry("公司機密", "dict-company-secret-zh"),
            Map.entry("internal use only", "dict-internal-use-only"),
            Map.entry("confidential", "dict-confidential"),
            Map.entry("極機密", "dict-top-secret-zh"),
            Map.entry("最高機密", "dict-highest-secret-zh"),
            Map.entry("絕密", "dict-ultra-secret-zh"),
            Map.entry("strictly confidential", "dict-strictly-confidential"),
            Map.entry("top secret", "dict-top-secret")
    );

    private final DlpDictionaryProperties properties;
    private final DictionaryKeywordJpaRepository jpaRepository;
    private final DictionaryKeywordRepositoryPort repositoryPort;
    private final DictionaryKeywordReloaderPort reloaderPort;

    /**
     * 建立預設敏感詞典初始化器。
     *
     * @param properties     外部化敏感詞典屬性配置
     * @param jpaRepository  敏感詞典 JPA 儲存庫
     * @param repositoryPort 敏感詞典持久化出站埠
     * @param reloaderPort   敏感詞典自動機熱重載出站埠
     */
    public DlpDefaultDictionaryInitializer(
            DlpDictionaryProperties properties,
            DictionaryKeywordJpaRepository jpaRepository,
            DictionaryKeywordRepositoryPort repositoryPort,
            DictionaryKeywordReloaderPort reloaderPort
    ) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.jpaRepository = Objects.requireNonNull(jpaRepository, "jpaRepository must not be null");
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
        this.reloaderPort = Objects.requireNonNull(reloaderPort, "reloaderPort must not be null");
    }

    /**
     * 啟動時冪等預載預設敏感詞典並將資料庫中所有啟用詞彙熱載入至記憶體自動機快照。
     *
     * @param args 應用啟動參數
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Instant now = Instant.now();
        int seeded = 0;

        // 優先預載具獨立高風險分數之加權詞彙（確保重複配置時由高風險分勝出）
        for (Map.Entry<String, Double> entry : properties.getWeightedKeywords().entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank() || entry.getValue() == null) {
                continue;
            }
            seeded += seedIfAbsent(entry.getKey(), entry.getValue(), "系統內建高風險機密等級標記", now);
        }

        // 接著預載一般敏感詞彙（套用 defaultScore）
        for (String keyword : properties.getKeywords()) {
            if (keyword == null || keyword.isBlank()) {
                continue;
            }
            seeded += seedIfAbsent(keyword, properties.getDefaultScore(), "系統內建一般內部敏感標記", now);
        }

        var activeKeywords = repositoryPort.findAllEnabled();
        reloaderPort.reload(activeKeywords);
        log.info(
                "[DLP-DICTIONARY] Default dictionary initialization completed: newlySeeded={}, activeLoaded={}",
                seeded,
                activeKeywords.size()
        );
    }

    private int seedIfAbsent(String keyword, double score, String description, Instant now) {
        String trimmed = keyword.trim();
        String normalized = trimmed.toLowerCase(Locale.ROOT);
        if (jpaRepository.existsByNormalizedKeyword(normalized)) {
            return 0;
        }
        String keywordId = resolveDeterministicId(normalized);
        if (jpaRepository.existsById(keywordId)) {
            return 0;
        }
        DictionaryKeywordEntity entity = DictionaryKeywordEntity.create(
                keywordId,
                trimmed,
                DEFAULT_CATEGORY,
                score,
                description,
                true,
                true,
                now
        );
        jpaRepository.saveAndFlush(entity);
        return 1;
    }

    private static String resolveDeterministicId(String normalizedKeyword) {
        String known = BUILT_IN_READABLE_IDS.get(normalizedKeyword);
        if (known != null) {
            return known;
        }
        return "dict-cfg-" + sha256Prefix16(normalizedKeyword);
    }

    private static String sha256Prefix16(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 16);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", ex);
        }
    }
}
