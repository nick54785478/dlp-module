package com.dlp.application.port.out;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import java.util.List;

/**
 * L1 企業精準名單比對（Exact Data Match, EDM）出站埠（Outbound Port）。
 * <p>
 * 對應設計文件中的精準名單比對能力（預計由 Google Guava BloomFilter 搭配單向雜湊適配器實作），
 * 能在不存放客戶或員工明文名單的前提下，快速比對文本是否外洩既有資料庫中的精準紀錄。
 */
public interface ExactDataMatcherPort {

    /**
     * 針對待檢文本執行企業精準機密名單雜湊比對。
     *
     * @param content 待掃描純文字內容
     * @return 命中精準名單的偵測結果清單
     */
    List<DetectionFindingGottenResult> detect(String content);
}
