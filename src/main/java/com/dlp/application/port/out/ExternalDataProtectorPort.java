package com.dlp.application.port.out;

import com.dlp.application.shared.dto.DetectionFindingGottenResult;
import com.dlp.application.shared.dto.ProtectionGottenResult;
import java.util.List;

/**
 * 外部可逆保護（KMS／加密／代幣化）委派出站埠（Outbound Port）。
 * <p>
 * 嚴守 DLP 與 KMS 職責邊界：當策略判定需對命中機敏資料執行可逆加密（如 AES-GCM、FPE）
 * 或代幣化（Tokenization）時，由應用層透過本埠將命中區間委派給外部 KMS 或獨立加密服務處理，
 * 本 DLP 模組絕不持有主金鑰或直接承擔金鑰生命週期管理。
 */
public interface ExternalDataProtectorPort {

    /**
     * 將文本中命中的機敏區間委派外部 KMS／加密服務進行可逆保護並回填替換結果。
     *
     * @param originalContent 原始文字內容
     * @param findings        需要進行可逆加密或代幣化的機敏資料命中清單
     * @param traceId         外部追蹤識別碼，供 KMS 存取稽核關聯
     * @return 外部可逆保護執行結果 DTO（含替換後文字與服務參考資訊）
     */
    ProtectionGottenResult protect(
            String originalContent,
            List<DetectionFindingGottenResult> findings,
            String traceId
    );
}
