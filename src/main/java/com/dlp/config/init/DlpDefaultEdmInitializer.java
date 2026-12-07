package com.dlp.config.init;

import com.dlp.application.port.out.EdmFingerprintReloaderPort;
import com.dlp.application.port.out.EdmFingerprintRepositoryPort;
import com.dlp.config.properties.DlpEdmProperties;
import com.dlp.infrastructure.engine.detection.edm.support.EdmTokenNormalizer;
import com.dlp.infrastructure.persistence.edm.entity.EdmFingerprintEntity;
import com.dlp.infrastructure.persistence.edm.repository.EdmFingerprintJpaRepository;
import java.time.Instant;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 預設 L1 企業精準名單（EDM）指紋庫啟動初始化與熱載入器（Configuration Layer - Init）。
 * <p>
 * 嚴守零明文組態原則（已移除 {@code seed-values} 明文設定），於應用啟動時執行兩項任務：
 * <ol>
 *   <li>以冪等方式將 {@link DlpEdmProperties#getPrehashedFingerprints()} 中配置的 64 碼預先雜湊指紋
 *       寫入 {@code dlp_edm_fingerprint}（標記 {@code builtIn = true}）；若資料庫已存在相同指紋則不覆寫。</li>
 *   <li>自資料庫載入所有啟用中之指紋（包含維運人員透過 {@code /api/v1/dlp/edm-fingerprints} API 新增之動態指紋），
 *       呼叫 {@link EdmFingerprintReloaderPort#reload(java.util.List)} 同步刷新線上
 *       {@code BloomFilterEdmEngine} 不可變快照。</li>
 * </ol>
 */
@Component
@Order(17)
public class DlpDefaultEdmInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DlpDefaultEdmInitializer.class);

    /** 啟動配置預載指紋之預設資料集分類 */
    public static final String DEFAULT_DATASET_NAME = "DEFAULT_SEED";

    private final DlpEdmProperties properties;
    private final EdmFingerprintJpaRepository jpaRepository;
    private final EdmFingerprintRepositoryPort repositoryPort;
    private final EdmFingerprintReloaderPort reloaderPort;

    /**
     * 建立預設 EDM 指紋庫初始化器。
     *
     * @param properties     EDM 外部化屬性配置
     * @param jpaRepository  EDM 指紋 JPA 儲存庫
     * @param repositoryPort EDM 指紋持久化出站埠
     * @param reloaderPort   EDM 快照熱重載出站埠
     */
    public DlpDefaultEdmInitializer(
            DlpEdmProperties properties,
            EdmFingerprintJpaRepository jpaRepository,
            EdmFingerprintRepositoryPort repositoryPort,
            EdmFingerprintReloaderPort reloaderPort
    ) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.jpaRepository = Objects.requireNonNull(jpaRepository, "jpaRepository must not be null");
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
        this.reloaderPort = Objects.requireNonNull(reloaderPort, "reloaderPort must not be null");
    }

    /**
     * 啟動時冪等預載配置之預先雜湊指紋，並以資料庫全部啟用指紋刷新線上 {@code BloomFilter} 快照。
     *
     * @param args 應用啟動參數
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Instant now = Instant.now();
        int seeded = 0;

        for (String prehashed : properties.getPrehashedFingerprints()) {
            if (prehashed == null || prehashed.isBlank()) {
                continue;
            }
            String normalizedHash = EdmTokenNormalizer.normalizePrehashedFingerprint(prehashed);
            seeded += seedIfAbsent(normalizedHash, "系統配置預先雜湊指紋", now);
        }

        var activeFingerprints = repositoryPort.findAllEnabled();
        reloaderPort.reload(activeFingerprints);
        log.info(
                "[DLP-EDM] Default EDM fingerprint initialization completed: newlySeeded={}, activeLoaded={}",
                seeded,
                activeFingerprints.size()
        );
    }

    private int seedIfAbsent(String fingerprintHash, String description, Instant now) {
        if (jpaRepository.existsByFingerprintHash(fingerprintHash)) {
            return 0;
        }
        String deterministicId = "edm-seed-" + fingerprintHash.substring(0, 16);
        if (jpaRepository.existsById(deterministicId)) {
            return 0;
        }
        EdmFingerprintEntity entity = EdmFingerprintEntity.create(
                deterministicId,
                fingerprintHash,
                DEFAULT_DATASET_NAME,
                null,
                null,
                description,
                true,
                true,
                now
        );
        jpaRepository.saveAndFlush(entity);
        return 1;
    }
}
