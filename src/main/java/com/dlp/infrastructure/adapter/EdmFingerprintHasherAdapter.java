package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.EdmFingerprintHasherPort;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.config.properties.DlpEdmProperties;
import com.dlp.infrastructure.engine.detection.edm.support.EdmTokenNormalizer;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * EDM 指紋驗證與加鹽雜湊轉換出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link EdmFingerprintHasherPort}，協調 {@link DlpEdmProperties}、{@link EdmTokenNormalizer}
 * 與 {@link DataMaskingEngine}，使應用層無須直接耦合雜湊演算法、鹽值屬性與遮罩引擎。
 */
@Component
public class EdmFingerprintHasherAdapter implements EdmFingerprintHasherPort {

    private final DlpEdmProperties properties;
    private final DataMaskingEngine dataMaskingEngine;

    /**
     * 建立 EDM 指紋雜湊轉換適配器。
     *
     * @param properties        EDM 外部化屬性配置（提供鹽值、分隔符正規化與原值匯入開關）
     * @param dataMaskingEngine 無金鑰不可逆遮罩引擎（供產出無明文 {@code maskedHint}）
     */
    public EdmFingerprintHasherAdapter(DlpEdmProperties properties, DataMaskingEngine dataMaskingEngine) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.dataMaskingEngine = Objects.requireNonNull(dataMaskingEngine, "dataMaskingEngine must not be null");
    }

    @Override
    public boolean isRawImportAllowed() {
        return properties.isAllowRawImport();
    }

    @Override
    public String normalizePrehashed(String prehashedFingerprint) {
        return EdmTokenNormalizer.normalizePrehashedFingerprint(prehashedFingerprint);
    }

    @Override
    public String hashRawValue(String rawValue) {
        if (!properties.isAllowRawImport()) {
            throw new IllegalArgumentException(
                    "Raw value EDM import is disabled (dlp.edm.allow-raw-import=false)");
        }
        String salt = properties.getSalt();
        if (salt == null || salt.isBlank()) {
            throw new IllegalArgumentException("EDM salt must not be blank when hashing raw values");
        }
        String hash = EdmTokenNormalizer.fingerprintRaw(rawValue, salt, properties.isStripSeparators());
        if (hash.isEmpty()) {
            throw new IllegalArgumentException("rawValue must not be empty after normalization");
        }
        return hash;
    }

    @Override
    public String generateMaskedHint(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return null;
        }
        return dataMaskingEngine.maskSegment(rawValue.trim(), MaskingMode.PARTIAL_MASK);
    }
}
