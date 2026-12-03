package com.dlp.application.shared.dto;

import java.util.Map;

/**
 * 外部可逆保護（加密／代幣化）結果 DTO（Pure Data Carrier）。
 * <p>
 * 承載外部 KMS／加密服務對命中機敏區間完成可逆保護後的替換內容與參考資訊。
 * DLP 模組本身不持有任何加解密金鑰，僅透過此結果回填保護後文本。
 *
 * @param protectedContent   完成外部加密或代幣化替換後的文字內容
 * @param protectionProvider 執行可逆保護之外部服務或金鑰參考識別名稱
 * @param referenceMetadata  外部服務回傳之追蹤或金鑰版本中繼資料（不含金鑰明文）
 */
public record ProtectionGottenResult(
        String protectedContent,
        String protectionProvider,
        Map<String, String> referenceMetadata
) {
}
