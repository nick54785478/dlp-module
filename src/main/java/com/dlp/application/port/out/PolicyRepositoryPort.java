package com.dlp.application.port.out;

import com.dlp.application.shared.command.SavePolicyCommand;
import com.dlp.application.shared.dto.PolicyGottenResult;
import com.dlp.application.shared.dto.PolicySearchedResult;
import com.dlp.application.shared.query.ListPolicyQuery;
import com.dlp.application.shared.vo.PolicyId;
import java.util.Optional;

/**
 * DLP 防護策略持久化存取出站埠（Outbound Port）。
 * <p>
 * 定義防護策略的讀取、檢索與儲存合約，由基礎設施層的持久化適配器實作
 * （可對接關聯式資料庫、YAML 設定檔或記憶體儲存），嚴禁暴露 ORM 實體或資料庫技術物件。
 */
public interface PolicyRepositoryPort {

    /**
     * 儲存或更新一筆 DLP 防護策略資料。
     *
     * @param command 待儲存的防護策略寫入命令
     */
    void save(SavePolicyCommand command);

    /**
     * 依策略識別碼查詢單一防護策略。
     *
     * @param policyId 策略唯一識別碼
     * @return 查詢結果，查無資料時回傳 {@link Optional#empty()}
     */
    Optional<PolicyGottenResult> findById(PolicyId policyId);

    /**
     * 取得目前系統設定的預設啟用防護策略。
     *
     * @return 預設防護策略，若尚未配置預設策略則回傳 {@link Optional#empty()}
     */
    Optional<PolicyGottenResult> findDefaultPolicy();

    /**
     * 依查詢條件檢索符合之防護策略清單。
     *
     * @param query 策略檢索條件物件
     * @return 符合條件的策略檢索結果集合 DTO
     */
    PolicySearchedResult search(ListPolicyQuery query);

    /**
     * 檢查指定策略名稱是否已存在於儲存庫中。
     *
     * @param name 策略名稱
     * @return {@code true} 表示該名稱已被使用
     */
    boolean existsByName(String name);
}
