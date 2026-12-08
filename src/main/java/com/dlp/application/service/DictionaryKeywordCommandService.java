package com.dlp.application.service;

import com.dlp.application.assembler.DictionaryKeywordDtoAssembler;
import com.dlp.application.port.in.CreateDictionaryKeywordUseCase;
import com.dlp.application.port.in.DeleteDictionaryKeywordUseCase;
import com.dlp.application.port.in.UpdateDictionaryKeywordUseCase;
import com.dlp.application.port.out.DictionaryKeywordReloaderPort;
import com.dlp.application.port.out.DictionaryKeywordRepositoryPort;
import com.dlp.application.shared.command.CreateDictionaryKeywordCommand;
import com.dlp.application.shared.command.DeleteDictionaryKeywordCommand;
import com.dlp.application.shared.command.SaveDictionaryKeywordCommand;
import com.dlp.application.shared.command.UpdateDictionaryKeywordCommand;
import com.dlp.application.shared.dto.DictionaryKeywordCreatedResult;
import com.dlp.application.shared.dto.DictionaryKeywordGottenResult;
import com.dlp.application.shared.dto.DictionaryKeywordUpdatedResult;
import com.dlp.application.shared.exception.DictionaryKeywordNotFoundException;
import com.dlp.application.shared.exception.DuplicateDictionaryKeywordException;
import com.dlp.application.shared.vo.DictionaryKeywordId;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 敏感詞典寫入端應用服務（CQRS CommandService）。
 * <p>
 * 實作 {@link CreateDictionaryKeywordUseCase}、{@link UpdateDictionaryKeywordUseCase} 與
 * {@link DeleteDictionaryKeywordUseCase}：
 * <ol>
 *   <li>驗證詞彙內容、分類與信心分數（0.0 ~ 1.0），並強制不分大小寫唯一性。</li>
 *   <li>保護系統預載之內建詞彙（{@code builtIn = true}），禁止硬刪除（應改以更新停用）。</li>
 *   <li>每次異動落盤後立即呼叫 {@link DictionaryKeywordReloaderPort#reload(List)}
 *       進行無鎖原子熱重載，免重啟即刻生效。</li>
 * </ol>
 */
@Service
@Transactional
public class DictionaryKeywordCommandService
        implements CreateDictionaryKeywordUseCase, UpdateDictionaryKeywordUseCase, DeleteDictionaryKeywordUseCase {

    private final DictionaryKeywordRepositoryPort repositoryPort;
    private final DictionaryKeywordReloaderPort reloaderPort;
    private final DictionaryKeywordDtoAssembler dtoAssembler;

    /**
     * 建立敏感詞典寫入端服務。
     *
     * @param repositoryPort 敏感詞典持久化出站埠
     * @param reloaderPort   敏感詞典自動機熱重載出站埠
     * @param dtoAssembler   敏感詞典應用層資料組裝器
     */
    public DictionaryKeywordCommandService(
            DictionaryKeywordRepositoryPort repositoryPort,
            DictionaryKeywordReloaderPort reloaderPort,
            DictionaryKeywordDtoAssembler dtoAssembler
    ) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
        this.reloaderPort = Objects.requireNonNull(reloaderPort, "reloaderPort must not be null");
        this.dtoAssembler = Objects.requireNonNull(dtoAssembler, "dtoAssembler must not be null");
    }

    /**
     * 新增一筆自訂敏感詞彙並立即觸發 Aho-Corasick 自動機熱重載。
     *
     * @param command 新增敏感詞彙命令物件
     * @return 建立完成之敏感詞彙結果 DTO
     * @throws NullPointerException                當 {@code command} 為 {@code null} 時拋出
     * @throws DuplicateDictionaryKeywordException 當不分大小寫之相同詞彙已存在時拋出
     * @throws IllegalArgumentException            當詞彙、分類空白或分數超出範圍時拋出
     */
    @Override
    public DictionaryKeywordCreatedResult execute(CreateDictionaryKeywordCommand command) {
        // 1. 驗證必要參數、正規化詞彙小寫鍵與大寫分類，並檢核信心分數範圍（0.0 ~ 1.0）
        Objects.requireNonNull(command, "command must not be null");
        String trimmedKeyword = requireNonBlank(command.keyword(), "keyword");
        String normalizedKeyword = trimmedKeyword.toLowerCase(Locale.ROOT);
        String normalizedCategory = requireNonBlank(command.category(), "category").toUpperCase(Locale.ROOT);
        validateScore(command.confidenceScore());

        // 2. 檢查不分大小寫之詞彙唯一性（衝突時拋出 409 對應例外）
        if (repositoryPort.existsByNormalizedKeyword(normalizedKeyword)) {
            throw new DuplicateDictionaryKeywordException(trimmedKeyword);
        }

        // 3. 組裝自訂詞彙寫入命令（配發 dict-UUID 識別碼，builtIn=false 可於後續刪除）
        SaveDictionaryKeywordCommand toSave = new SaveDictionaryKeywordCommand(
                new DictionaryKeywordId("dict-" + UUID.randomUUID()),
                trimmedKeyword,
                normalizedKeyword,
                normalizedCategory,
                command.confidenceScore(),
                normalizeDescription(command.description()),
                false,
                command.enabled(),
                Instant.now()
        );

        // 4. 寫入資料庫並以最新啟用詞典觸發 Aho-Corasick 自動機無鎖熱重載，再組裝建立結果 DTO
        repositoryPort.save(toSave);
        reloaderPort.reload(repositoryPort.findAllEnabled());
        return dtoAssembler.toCreatedResult(toSave);
    }

    /**
     * 更新既有敏感詞彙設定（分類、信心分數、說明與啟停狀態）並立即熱重載。
     *
     * @param command 更新敏感詞彙命令物件
     * @return 更新完成之敏感詞彙結果 DTO
     * @throws NullPointerException               當 {@code command} 或 {@code keywordId} 為 {@code null} 時拋出
     * @throws DictionaryKeywordNotFoundException 當查無指定識別碼時拋出
     * @throws IllegalArgumentException           當分類空白或分數超出範圍時拋出
     */
    @Override
    public DictionaryKeywordUpdatedResult execute(UpdateDictionaryKeywordCommand command) {
        // 1. 驗證必要識別碼、分類與信心分數範圍
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(command.keywordId(), "keywordId must not be null");
        String normalizedCategory = requireNonBlank(command.category(), "category").toUpperCase(Locale.ROOT);
        validateScore(command.confidenceScore());

        // 2. 查詢既有詞彙（查無時拋出 404 對應例外），保留不可變之原始詞彙與內建旗標
        DictionaryKeywordGottenResult existing = repositoryPort.findById(command.keywordId())
                .orElseThrow(() -> new DictionaryKeywordNotFoundException(
                        "Dictionary keyword not found: " + command.keywordId().value()));

        // 3. 寫入更新設定並立即熱重載 Aho-Corasick 自動機快照，最後回傳更新完成 DTO
        SaveDictionaryKeywordCommand toUpdate = new SaveDictionaryKeywordCommand(
                existing.keywordId(),
                existing.keyword(),
                existing.normalizedKeyword(),
                normalizedCategory,
                command.confidenceScore(),
                normalizeDescription(command.description()),
                existing.builtIn(),
                command.enabled(),
                Instant.now()
        );
        repositoryPort.save(toUpdate);
        reloaderPort.reload(repositoryPort.findAllEnabled());
        return dtoAssembler.toUpdatedResult(toUpdate);
    }

    /**
     * 刪除自訂敏感詞彙並立即熱重載；系統內建詞彙不可硬刪除。
     *
     * @param command 刪除敏感詞彙命令物件
     * @throws NullPointerException               當 {@code command} 或 {@code keywordId} 為 {@code null} 時拋出
     * @throws DictionaryKeywordNotFoundException 當查無指定識別碼時拋出
     * @throws IllegalArgumentException           當嘗試刪除系統內建詞彙時拋出
     */
    @Override
    public void execute(DeleteDictionaryKeywordCommand command) {
        // 1. 驗證必要識別碼並載入目標詞彙（查無時拋出 404 對應例外）
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(command.keywordId(), "keywordId must not be null");

        DictionaryKeywordGottenResult existing = repositoryPort.findById(command.keywordId())
                .orElseThrow(() -> new DictionaryKeywordNotFoundException(
                        "Dictionary keyword not found: " + command.keywordId().value()));

        // 2. 保護系統內建詞彙（builtIn=true 禁止硬刪除，應改以 PUT 停用）
        if (existing.builtIn()) {
            throw new IllegalArgumentException(
                    "Built-in dictionary keyword cannot be deleted; disable it via PUT instead: "
                            + existing.keywordId().value());
        }

        // 3. 刪除自訂詞彙並立即熱重載線上 Aho-Corasick 自動機
        repositoryPort.deleteById(existing.keywordId());
        reloaderPort.reload(repositoryPort.findAllEnabled());
    }

    /**
     * 檢核敏感詞信心分數須為合法有限值且介於 {@code 0.0} 與 {@code 1.0} 之間。
     *
     * @param score 詞彙命中信心分數
     * @throws IllegalArgumentException 當分數為 {@code NaN} 或超出範圍時拋出
     */
    private static void validateScore(double score) {
        if (Double.isNaN(score) || score < 0.0 || score > 1.0) {
            throw new IllegalArgumentException("confidenceScore must be between 0.0 and 1.0");
        }
    }

    /**
     * 檢核必要字串欄位不得為 {@code null} 或空白，並回傳去除前後空白之正規化字串。
     *
     * @param value     待檢核字串
     * @param fieldName 欄位名稱（供錯誤訊息定位用）
     * @return 去除前後空白之非空字串
     * @throws IllegalArgumentException 當字串為 {@code null} 或僅含空白時拋出
     */
    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
        return value.trim();
    }

    /**
     * 正規化選填說明欄位，將 {@code null} 轉為空字串並去除前後空白。
     *
     * @param description 原始說明字串（可為 {@code null}）
     * @return 正規化後之非空說明字串
     */
    private static String normalizeDescription(String description) {
        return description == null ? "" : description.trim();
    }
}
