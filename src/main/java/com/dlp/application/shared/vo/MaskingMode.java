package com.dlp.application.shared.vo;

/**
 * 不可逆遮罩模式列舉值物件（Value Object）。
 * <p>
 * 定義 DLP 模組本身可執行的無金鑰去敏遮罩方式（可逆加密則交由外部 KMS／加密模組處理）。
 */
public enum MaskingMode {

    /** 部分遮罩，保留前後少數特徵字元（例如 A12****789） */
    PARTIAL_MASK,

    /** 完全遮蔽並替換為統一標記（例如 [REDACTED]） */
    FULL_REDACT,

    /** 以不可逆單向雜湊值替換原始內容 */
    ONE_WAY_HASH
}
