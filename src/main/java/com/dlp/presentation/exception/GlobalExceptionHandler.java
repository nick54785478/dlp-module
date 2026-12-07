package com.dlp.presentation.exception;

import com.dlp.application.shared.exception.AuditNotFoundException;
import com.dlp.application.shared.exception.DictionaryKeywordNotFoundException;
import com.dlp.application.shared.exception.DocumentExtractionException;
import com.dlp.application.shared.exception.DuplicateDictionaryKeywordException;
import com.dlp.application.shared.exception.DuplicateEdmFingerprintException;
import com.dlp.application.shared.exception.DuplicatePatternRuleCodeException;
import com.dlp.application.shared.exception.DuplicatePolicyNameException;
import com.dlp.application.shared.exception.EdmFingerprintNotFoundException;
import com.dlp.application.shared.exception.PatternRuleNotFoundException;
import com.dlp.application.shared.exception.PolicyNotFoundException;
import com.dlp.application.shared.exception.PolicyRuleNotFoundException;
import com.dlp.presentation.resource.out.ErrorOccurredResource;
import java.time.Instant;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * DLP 表現層全域例外攔截器。
 * <p>
 * 統一將應用層業務例外與參數驗證錯誤轉換為標準 {@link ErrorOccurredResource} 格式回傳。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 處理查無防護策略例外，回傳 HTTP 404。
     *
     * @param ex 查無策略例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(PolicyNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorOccurredResource onPolicyMissing(PolicyNotFoundException ex) {
        return new ErrorOccurredResource("DLP_POLICY_NOT_FOUND", ex.getMessage(), Instant.now());
    }

    /**
     * 處理策略名稱重複例外，回傳 HTTP 409。
     *
     * @param ex 名稱重複例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(DuplicatePolicyNameException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorOccurredResource onDuplicatePolicy(DuplicatePolicyNameException ex) {
        return new ErrorOccurredResource("DLP_POLICY_CONFLICT", ex.getMessage(), Instant.now());
    }

    /**
     * 處理查無 L1 正則偵測規則例外，回傳 HTTP 404。
     *
     * @param ex 查無正則規則例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(PatternRuleNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorOccurredResource onPatternRuleMissing(PatternRuleNotFoundException ex) {
        return new ErrorOccurredResource("DLP_PATTERN_RULE_NOT_FOUND", ex.getMessage(), Instant.now());
    }

    /**
     * 處理正則偵測規則業務代碼重複例外，回傳 HTTP 409。
     *
     * @param ex 規則代碼重複例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(DuplicatePatternRuleCodeException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorOccurredResource onDuplicatePatternRuleCode(DuplicatePatternRuleCodeException ex) {
        return new ErrorOccurredResource("DLP_PATTERN_RULE_CONFLICT", ex.getMessage(), Instant.now());
    }

    /**
     * 處理查無策略級規則覆寫設定例外，回傳 HTTP 404。
     *
     * @param ex 查無策略規則覆寫例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(PolicyRuleNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorOccurredResource onPolicyRuleMissing(PolicyRuleNotFoundException ex) {
        return new ErrorOccurredResource("DLP_POLICY_RULE_NOT_FOUND", ex.getMessage(), Instant.now());
    }

    /**
     * 處理查無敏感詞典詞彙例外，回傳 HTTP 404。
     *
     * @param ex 查無敏感詞彙例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(DictionaryKeywordNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorOccurredResource onDictionaryKeywordMissing(DictionaryKeywordNotFoundException ex) {
        return new ErrorOccurredResource("DLP_DICTIONARY_KEYWORD_NOT_FOUND", ex.getMessage(), Instant.now());
    }

    /**
     * 處理敏感詞典詞彙重複（不分大小寫）例外，回傳 HTTP 409。
     *
     * @param ex 敏感詞彙重複例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(DuplicateDictionaryKeywordException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorOccurredResource onDuplicateDictionaryKeyword(DuplicateDictionaryKeywordException ex) {
        return new ErrorOccurredResource("DLP_DICTIONARY_KEYWORD_CONFLICT", ex.getMessage(), Instant.now());
    }

    /**
     * 處理查無 EDM 指紋條目例外，回傳 HTTP 404。
     *
     * @param ex 查無 EDM 指紋例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(EdmFingerprintNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorOccurredResource onEdmFingerprintMissing(EdmFingerprintNotFoundException ex) {
        return new ErrorOccurredResource("DLP_EDM_FINGERPRINT_NOT_FOUND", ex.getMessage(), Instant.now());
    }

    /**
     * 處理 EDM 指紋重複例外，回傳 HTTP 409。
     *
     * @param ex EDM 指紋重複例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(DuplicateEdmFingerprintException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorOccurredResource onDuplicateEdmFingerprint(DuplicateEdmFingerprintException ex) {
        return new ErrorOccurredResource("DLP_EDM_FINGERPRINT_CONFLICT", ex.getMessage(), Instant.now());
    }

    /**
     * 處理查無掃描稽核紀錄例外，回傳 HTTP 404。
     *
     * @param ex 查無掃描稽核例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(AuditNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorOccurredResource onAuditMissing(AuditNotFoundException ex) {
        return new ErrorOccurredResource("DLP_AUDIT_NOT_FOUND", ex.getMessage(), Instant.now());
    }

    /**
     * 處理查詢參數或路徑參數型別轉換失敗（如非法列舉值或時間格式），回傳 HTTP 400。
     *
     * @param ex 參數型別不符例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorOccurredResource onTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String message = "Invalid parameter '" + ex.getName() + "': " + ex.getValue();
        return new ErrorOccurredResource("DLP_INVALID_PARAMETER", message, Instant.now());
    }

    /**
     * 處理不合法參數或門檻規則檢核失敗，回傳 HTTP 400。
     *
     * @param ex 參數不合法例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorOccurredResource onInvalidArgument(IllegalArgumentException ex) {
        return new ErrorOccurredResource("DLP_INVALID_ARGUMENT", ex.getMessage(), Instant.now());
    }

    /**
     * 處理 Bean Validation 欄位驗證失敗，回傳 HTTP 400。
     *
     * @param ex 驗證失敗例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorOccurredResource onValidationFailed(MethodArgumentNotValidException ex) {
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return new ErrorOccurredResource("DLP_VALIDATION_FAILED", details, Instant.now());
    }

    /**
     * 處理請求 JSON 格式錯誤或非法列舉值解析失敗，回傳 HTTP 400。
     *
     * @param ex 訊息無法解析例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorOccurredResource onUnreadablePayload(HttpMessageNotReadableException ex) {
        return new ErrorOccurredResource("DLP_MALFORMED_REQUEST", "Invalid JSON payload or field value", Instant.now());
    }

    /**
     * 處理檔案擷取失敗或安全邊界攔截例外，依原因對應 HTTP 400、413 或 422。
     *
     * @param ex 文件內容擷取例外
     * @return 對應狀態碼之錯誤回應載體
     */
    @ExceptionHandler(DocumentExtractionException.class)
    public ResponseEntity<ErrorOccurredResource> onDocumentExtractionFailed(DocumentExtractionException ex) {
        int statusCode = switch (ex.getReason()) {
            case EMPTY_DOCUMENT -> 400;
            case FILE_TOO_LARGE -> 413;
            case ZIP_BOMB_DETECTED, MAX_NESTING_DEPTH_EXCEEDED, MAX_ARCHIVE_ENTRIES_EXCEEDED, EXTRACTION_FAILED -> 422;
        };
        String errorCode = "DLP_" + ex.getReason().name();
        return ResponseEntity.status(statusCode)
                .body(new ErrorOccurredResource(errorCode, ex.getMessage(), Instant.now()));
    }

    /**
     * 處理 Spring Multipart 上傳檔案超過伺服器體積上限例外，回傳 HTTP 413。
     *
     * @param ex 上傳檔案過大例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorOccurredResource> onMaxUploadSizeExceeded(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(413)
                .body(new ErrorOccurredResource("DLP_FILE_TOO_LARGE", "Uploaded file exceeds maximum allowed size", Instant.now()));
    }

    /**
     * 處理尚未配置外部可逆保護（KMS）適配器之情況，回傳 HTTP 501。
     *
     * @param ex 未支援操作例外
     * @return 錯誤回應載體
     */
    @ExceptionHandler(UnsupportedOperationException.class)
    @ResponseStatus(HttpStatus.NOT_IMPLEMENTED)
    public ErrorOccurredResource onUnsupportedOperation(UnsupportedOperationException ex) {
        return new ErrorOccurredResource("DLP_NOT_CONFIGURED", ex.getMessage(), Instant.now());
    }
}
