package com.dlp.application.port.out;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import java.util.List;

/**
 * L1 多關鍵字敏感詞典掃描出站埠（Outbound Port）。
 * <p>
 * 對應設計文件中的敏感詞典比對能力（預計由 Aho-Corasick 演算法適配器實作），
 * 支援單次掃描同時命中大量企業機密等級標記、內部專案代號與敏感黑名單詞彙。
 */
public interface DictionaryDetectorPort {

    /**
     * 使用敏感詞典掃描待檢文本並回傳所有命中區間。
     *
     * @param content 待掃描純文字內容
     * @return 敏感詞典命中結果清單
     */
    List<DetectionFindingGottenResult> detect(String content);
}
