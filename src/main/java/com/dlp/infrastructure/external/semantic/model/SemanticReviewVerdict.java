package com.dlp.infrastructure.external.semantic.model;

import java.util.Locale;

/**
 * 本地 Ollama 語意風險複檢結構化判定結果（Pure Data Carrier）。
 *
 * @param sensitive  模型是否判定文本包含企業語意機敏資訊
 * @param confidence 語意風險信心分數（0.0 ~ 1.0）
 * @param category   語意風險子分類
 * @param excerpt    模型摘錄之代表性關鍵片段（僅供區間定位與即時遮罩，嚴禁直接落盤）
 * @param reason     簡短風險歸因說明
 */
public record SemanticReviewVerdict(
        boolean sensitive,
        double confidence,
        SemanticCategory category,
        String excerpt,
        String reason
) {

    /**
     * 語意複檢辨識之非結構化機密子分類。
     */
    public enum SemanticCategory {
        /** 商業合約、保密條款、授權金額 */
        CONTRACT,
        /** 專有原始碼、演算法實作、系統架構機密 */
        SOURCE_CODE,
        /** 未公開財報、營收數據、核心報價單 */
        FINANCIAL_REPORT,
        /** 併購計畫、產品路線圖、內部策略規劃 */
        STRATEGIC_PLAN,
        /** 其他高敏商業語意內容 */
        OTHER_CONFIDENTIAL,
        /** 無語意機密風險 */
        NONE;

        /**
         * 寬鬆解析模型輸出之分類字串；若未知則依 {@code sensitive} 狀態安全歸類。
         *
         * @param raw       模型輸出原始分類字串
         * @param sensitive 是否判定為敏感
         * @return 對應之標準分類枚舉
         */
        public static SemanticCategory fromRaw(String raw, boolean sensitive) {
            if (raw == null || raw.isBlank()) {
                return sensitive ? OTHER_CONFIDENTIAL : NONE;
            }
            String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
            for (SemanticCategory candidate : values()) {
                if (candidate.name().equals(normalized)) {
                    return candidate;
                }
            }
            return sensitive ? OTHER_CONFIDENTIAL : NONE;
        }
    }

    /**
     * 建立語意判定載體並確保分數落於 [0.0, 1.0]。
     */
    public SemanticReviewVerdict {
        confidence = Double.isNaN(confidence) ? 0.0 : Math.max(0.0, Math.min(1.0, confidence));
        category = category == null ? (sensitive ? SemanticCategory.OTHER_CONFIDENTIAL : SemanticCategory.NONE) : category;
        excerpt = excerpt == null ? "" : excerpt.trim();
        reason = reason == null ? "" : reason.trim();
    }
}
