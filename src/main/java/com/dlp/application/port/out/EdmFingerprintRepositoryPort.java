package com.dlp.application.port.out;

import com.dlp.application.shared.dto.EdmFingerprintGottenResult;
import com.dlp.application.shared.dto.EdmFingerprintSearchedResult;
import com.dlp.application.shared.query.ListEdmFingerprintQuery;
import com.dlp.application.shared.vo.EdmFingerprintId;
import java.util.List;
import java.util.Optional;

/**
 * 企業精準名單（EDM）指紋庫持久化存取出站埠（Outbound Port）。
 * <p>
 * 僅傳遞應用層 DTO／VO／Query，隔離底層 ORM 與資料庫技術細節；所有落盤與查詢均嚴守零明文原則。
 */
public interface EdmFingerprintRepositoryPort {

    /**
     * 儲存（新增或更新）單筆 EDM 指紋條目。
     *
     * @param fingerprint 待儲存之指紋 DTO
     * @return 持久化完成之指紋 DTO
     */
    EdmFingerprintGottenResult save(EdmFingerprintGottenResult fingerprint);

    /**
     * 批次儲存多筆新增之 EDM 指紋條目。
     *
     * @param fingerprints 待批次寫入之指紋 DTO 清單
     * @return 持久化完成之指紋 DTO 清單
     */
    List<EdmFingerprintGottenResult> saveAll(List<EdmFingerprintGottenResult> fingerprints);

    /**
     * 依指紋識別碼查詢單筆條目。
     *
     * @param fingerprintId 指紋識別碼
     * @return 查詢結果（若存在）
     */
    Optional<EdmFingerprintGottenResult> findById(EdmFingerprintId fingerprintId);

    /**
     * 檢查指定 64 碼小寫 Salted SHA-256 指紋是否已存在。
     *
     * @param fingerprintHash 64 碼小寫指紋
     * @return {@code true} 表示已存在
     */
    boolean existsByFingerprintHash(String fingerprintHash);

    /**
     * 依啟用狀態、資料集分類與關鍵字分頁檢索指紋清單。
     *
     * @param query 複合分頁查詢條件
     * @return 分頁檢索結果 DTO
     */
    EdmFingerprintSearchedResult search(ListEdmFingerprintQuery query);

    /**
     * 查詢全部啟用中之 EDM 指紋清單（供熱重載 {@code BloomFilter} 快照使用）。
     *
     * @return 全部啟用中之指紋 DTO 清單
     */
    List<EdmFingerprintGottenResult> findAllEnabled();

    /**
     * 依指紋識別碼刪除自訂條目。
     *
     * @param fingerprintId 欲刪除之指紋識別碼
     */
    void deleteById(EdmFingerprintId fingerprintId);
}
