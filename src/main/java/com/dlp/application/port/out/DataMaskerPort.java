package com.dlp.application.port.out;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.MaskingMode;
import java.util.List;

/**
 * 無金鑰不可逆資料遮罩出站埠（Outbound Port）。
 * <p>
 * 負責依指定遮罩模式（部分遮罩、全遮蔽或單向雜湊），將命中區間的機敏明文替換為去敏文字。
 * 本埠專司 DLP 職責內的不可逆保護，完全不涉及加密金鑰管理。
 */
public interface DataMaskerPort {

    /**
     * 依據命中區間與指定遮罩模式對原始文本進行不可逆去敏處理。
     *
     * @param originalContent 原始待處理文字內容
     * @param findings        需要遮罩的機敏資料命中結果清單
     * @param maskingMode     不可逆遮罩模式（PARTIAL_MASK / FULL_REDACT / ONE_WAY_HASH）
     * @return 完成去敏遮罩後的文字內容
     */
    String mask(
            String originalContent,
            List<DetectionFindingGottenResult> findings,
            MaskingMode maskingMode
    );
}
