package com.dlp.application.port.out;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import java.util.List;

/**
 * L2 本地端語意複檢出站埠（Outbound Port）。
 * <p>
 * 對應設計文件中的選配本地語意複檢層（預計由 Spring AI + 本地 Ollama 搭配小型語言模型實作），
 * 僅在規則與 NER 無法確定的高風險情境下（例如商業合約條款、原始碼外洩）進行語意判定。
 */
public interface SemanticReviewerPort {

    /**
     * 針對待檢文本與既有 L1 初步命中結果執行本地語意風險複檢。
     *
     * @param content            待複檢純文字內容
     * @param preliminaryFindings 前序偵測層產出之初步命中清單，供模型作為語境參考
     * @return 語意複檢後認定之機敏資料命中結果清單
     */
    List<DetectionFindingGottenResult> review(
            String content,
            List<DetectionFindingGottenResult> preliminaryFindings
    );
}
