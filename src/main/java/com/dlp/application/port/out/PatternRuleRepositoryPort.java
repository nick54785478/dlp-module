package com.dlp.application.port.out;

import com.dlp.application.shared.command.SavePatternRuleCommand;
import com.dlp.application.shared.dto.PatternRuleGottenResult;
import com.dlp.application.shared.dto.PatternRuleSearchedResult;
import com.dlp.application.shared.query.ListPatternRuleQuery;
import com.dlp.application.shared.vo.RuleId;
import java.util.List;
import java.util.Optional;

/**
 * L1 正則偵測規則持久化存取出站埠（Outbound Port）。
 * <p>
 * 遵循 {@code N + Repository + Port} 命名規範，隔離資料庫 ORM 實體細節，
 * 提供正則規則之新增／更新、單筆查詢、複合條件檢索與全量啟用規則讀取（供記憶體快照重載用）。
 */
public interface PatternRuleRepositoryPort {

    /**
     * 儲存或更新單筆 L1 正則偵測規則。
     *
     * @param command 待儲存之正則規則寫入命令
     */
    void save(SavePatternRuleCommand command);

    /**
     * 依規則識別碼查詢單筆正則偵測規則。
     *
     * @param ruleId 規則唯一識別碼
     * @return 查詢結果，查無時回傳 {@link Optional#empty()}
     */
    Optional<PatternRuleGottenResult> findById(RuleId ruleId);

    /**
     * 檢查指定業務規則代碼（{@code ruleCode}）是否已存在。
     *
     * @param ruleCode 業務規則代碼
     * @return {@code true} 表示該代碼已被使用
     */
    boolean existsByRuleCode(String ruleCode);

    /**
     * 依條件檢索符合之正則偵測規則清單。
     *
     * @param query 複合查詢條件物件
     * @return 規則檢索結果集合 DTO
     */
    PatternRuleSearchedResult search(ListPatternRuleQuery query);

    /**
     * 取得目前所有啟用中的正則偵測規則（供啟動與熱重載組裝記憶體快照使用）。
     *
     * @return 所有啟用中之正則規則清單
     */
    List<PatternRuleGottenResult> findAllEnabled();
}
