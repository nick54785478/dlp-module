package com.dlp.application.port.out;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.vo.SensitivityType;
import java.util.List;
import java.util.Set;

/**
 * L2 本地端命名實體辨識（NER）出站埠（Outbound Port）。
 * <p>
 * 對應設計文件中的選配本地 NER 辨識層（預計由 ONNX Runtime Java + DJL Tokenizers
 * 載入 GLiNER 等輕量本地模型實作），專門識別規則難以涵蓋的非結構化自然人姓名、地址與機構名稱。
 */
public interface NerDetectorPort {

    /**
     * 以本地 NER 模型辨識待檢文本中的非結構化機敏實體。
     *
     * @param content      待掃描純文字內容
     * @param enabledTypes 啟用的非結構化實體分類集合（如 PERSON_NAME、ADDRESS、ORGANIZATION）
     * @return NER 模型辨識之命中結果清單
     */
    List<DetectionFindingGottenResult> detect(String content, Set<SensitivityType> enabledTypes);
}
