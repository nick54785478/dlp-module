package com.dlp.infrastructure.adapter;

import com.dlp.application.port.out.DataMaskerPort;
import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.MaskingMode;
import com.dlp.application.shared.vo.TextSpan;
import com.dlp.infrastructure.engine.masking.DataMaskingEngine;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 無金鑰不可逆資料遮罩出站適配器（Outbound Adapter）。
 * <p>
 * 實作 {@link DataMaskerPort}，將應用層的機敏命中結果清單轉換為字元區間並委派
 * {@link DataMaskingEngine} 完成重疊區間合併與不可逆遮罩替換。
 */
@Component
public class DataMaskerAdapter implements DataMaskerPort {

    private final DataMaskingEngine dataMaskingEngine;

    /**
     * 建立資料遮罩出站適配器。
     *
     * @param dataMaskingEngine 底層無金鑰遮罩引擎
     */
    public DataMaskerAdapter(DataMaskingEngine dataMaskingEngine) {
        this.dataMaskingEngine = Objects.requireNonNull(dataMaskingEngine, "dataMaskingEngine must not be null");
    }

    /**
     * 依據命中明細與指定遮罩模式對原始文本執行不可逆遮罩。
     *
     * @param originalContent 原始文字內容
     * @param findings        機敏資料命中結果清單
     * @param maskingMode     不可逆遮罩模式
     * @return 完成去敏遮罩後的文字內容
     */
    @Override
    public String mask(
            String originalContent,
            List<DetectionFindingGottenResult> findings,
            MaskingMode maskingMode
    ) {
        if (findings == null || findings.isEmpty()) {
            return originalContent;
        }
        List<TextSpan> spans = findings.stream()
                .map(DetectionFindingGottenResult::span)
                .filter(Objects::nonNull)
                .toList();
        return dataMaskingEngine.applyMask(originalContent, spans, maskingMode);
    }
}
