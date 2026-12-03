package com.dlp.application.shared.dto;

import com.dlp.application.shared.vo.ConfidenceScore;
import com.dlp.application.shared.vo.SensitivityType;
import com.dlp.application.shared.vo.TextSpan;

/**
 * 單筆機敏資料偵測命中結果 DTO（Pure Data Carrier）。
 * <p>
 * 作為各層偵測埠（L1 規則、詞典、EDM 與 L2 NER、語意複檢）回傳之標準化資料載體，
 * 不含任何領域轉換邏輯。
 *
 * @param sensitivityType 命中的機敏資料分類
 * @param span            於文本中的起訖區間位置
 * @param score           綜合信心分數（含驗證與上下文加權）
 * @param detectorName    產出此命中的偵測器識別名稱
 * @param maskedSnippet   去敏後的證據片段（供稽核與摘要使用，不可含完整明文）
 */
public record DetectionFindingGottenResult(
        SensitivityType sensitivityType,
        TextSpan span,
        ConfidenceScore score,
        String detectorName,
        String maskedSnippet
) {
}
