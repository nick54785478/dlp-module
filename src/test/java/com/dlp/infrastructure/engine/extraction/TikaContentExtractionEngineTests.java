package com.dlp.infrastructure.engine.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dlp.application.shared.dto.ExtractedContentGottenResult;
import com.dlp.application.shared.exception.DocumentExtractionException;
import com.dlp.application.shared.exception.DocumentExtractionException.Reason;
import com.dlp.infrastructure.engine.extraction.model.ExtractionSecurityLimits;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

/**
 * {@link TikaContentExtractionEngine} 單元測試。
 * <p>
 * 驗證 Apache Tika 4.2.0 Magic Bytes 真實 MIME 辨識（防範假副檔名繞過）、
 * 合法 ZIP 壓縮檔遞迴抽字，以及檔案大小上限、壓縮遞迴深度上限與 ZIP Bomb 膨脹比率安全防護。
 */
class TikaContentExtractionEngineTests {

    private static final ExtractionSecurityLimits DEFAULT_LIMITS = new ExtractionSecurityLimits(
            1024 * 1024,
            50_000,
            2,
            10,
            2 * 1024 * 1024,
            50.0,
            1024
    );

    private final TikaContentExtractionEngine engine = new TikaContentExtractionEngine(DEFAULT_LIMITS);

    /**
     * Feature: Magic Bytes 真實格式辨識防範假副檔名繞過
     * Scenario: 將純文字檔或 ZIP 壓縮檔偽裝為 .jpg 副檔名時仍應正確辨識其真實 MIME 並抽出內部文字
     *   Given 一份內容為純文字卻命名為 photo.jpg 的檔案，以及一份偽裝為 avatar.png 的合法 ZIP 壓縮檔
     *   When 呼叫 TikaContentExtractionEngine.extract 進行擷取
     *   Then 兩者分別辨識為 text/plain 與 application/zip（不被假副檔名誤導），且完整抽出內部文字
     */
    @Test
    void shouldDetectTrueMimeTypeAndBypassFakeExtensions() throws IOException {
        byte[] fakeJpgText = "客戶身分證字號：A123456789".getBytes(StandardCharsets.UTF_8);
        ExtractedContentGottenResult textResult = engine.extract(fakeJpgText, "photo.jpg");

        assertThat(textResult.detectedMimeType()).isEqualTo("text/plain");
        assertThat(textResult.extractedText()).contains("A123456789");

        byte[] zipBytes = createZipWithSingleEntry("secret/customer.txt", "統編 24536806 聯絡信箱 ops@corp.tw");
        ExtractedContentGottenResult zipResult = engine.extract(zipBytes, "avatar.png");

        assertThat(zipResult.detectedMimeType()).isEqualTo("application/zip");
        assertThat(zipResult.extractedText()).contains("24536806").contains("ops@corp.tw");
    }

    /**
     * Feature: 檔案大小上限與空檔案防禦
     * Scenario: 空位元組應回報 EMPTY_DOCUMENT，超過單檔體積上限應回報 FILE_TOO_LARGE
     *   Given 一組上限設為 64 bytes 的擷取引擎
     *   When 分別傳入空陣列與 128 bytes 檔案
     *   Then 分別拋出 Reason.EMPTY_DOCUMENT 與 Reason.FILE_TOO_LARGE 之 DocumentExtractionException
     */
    @Test
    void shouldRejectEmptyOrOversizedDocuments() {
        TikaContentExtractionEngine strictEngine = new TikaContentExtractionEngine(
                new ExtractionSecurityLimits(64, 1000, 2, 10, 1024, 50.0, 512)
        );

        assertThatThrownBy(() -> strictEngine.extract(new byte[0], "empty.txt"))
                .isInstanceOf(DocumentExtractionException.class)
                .extracting(ex -> ((DocumentExtractionException) ex).getReason())
                .isEqualTo(Reason.EMPTY_DOCUMENT);

        byte[] oversized = "A".repeat(128).getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> strictEngine.extract(oversized, "large.txt"))
                .isInstanceOf(DocumentExtractionException.class)
                .extracting(ex -> ((DocumentExtractionException) ex).getReason())
                .isEqualTo(Reason.FILE_TOO_LARGE);
    }

    /**
     * Feature: 壓縮檔巢狀遞迴深度防護
     * Scenario: 當 ZIP 巢狀層數超過 maxArchiveDepth(2) 時應立即中止解壓並拋出異常
     *   Given 一個巢狀三層（level1 -> level2 -> level3）的 ZIP 壓縮檔
     *   When 傳入 maxArchiveDepth 為 2 的擷取引擎
     *   Then 拋出 Reason.MAX_NESTING_DEPTH_EXCEEDED 例外
     */
    @Test
    void shouldRejectArchiveExceedingMaxNestingDepth() throws IOException {
        byte[] level3 = createZipWithSingleEntry("deep.txt", "deep secret");
        byte[] level2 = createZipWithBinaryEntry("level3.zip", level3);
        byte[] level1 = createZipWithBinaryEntry("level2.zip", level2);

        assertThatThrownBy(() -> engine.extract(level1, "nested.zip"))
                .isInstanceOf(DocumentExtractionException.class)
                .extracting(ex -> ((DocumentExtractionException) ex).getReason())
                .isEqualTo(Reason.MAX_NESTING_DEPTH_EXCEEDED);
    }

    /**
     * Feature: ZIP Bomb 高膨脹比率防護
     * Scenario: 當壓縮檔內含高度重複字元導致膨脹倍率遠超安全上限時應立即攔截
     *   Given 一個壓縮後僅數百 bytes、解壓後達 200 KB 之高壓縮比模擬 ZIP Bomb
     *   When 傳入 maxCompressionRatio 為 50 倍的擷取引擎
     *   Then 解壓過程中即時偵測異常膨脹並拋出 Reason.ZIP_BOMB_DETECTED 例外
     */
    @Test
    void shouldDetectAndBlockZipBombByCompressionRatio() throws IOException {
        String repeatedZeros = "0".repeat(200_000);
        byte[] zipBomb = createZipWithSingleEntry("bomb.txt", repeatedZeros);

        assertThatThrownBy(() -> engine.extract(zipBomb, "bomb.zip"))
                .isInstanceOf(DocumentExtractionException.class)
                .extracting(ex -> ((DocumentExtractionException) ex).getReason())
                .isEqualTo(Reason.ZIP_BOMB_DETECTED);
    }

    /**
     * Feature: 壓縮檔條目數量上限防護
     * Scenario: 當壓縮檔內條目數超過 maxArchiveEntries(10) 時應拒絕展開
     *   Given 一個包含 12 個檔案條目的 ZIP 壓縮檔
     *   When 傳入 maxArchiveEntries 為 10 的擷取引擎
     *   Then 拋出 Reason.MAX_ARCHIVE_ENTRIES_EXCEEDED 例外
     */
    @Test
    void shouldRejectArchiveExceedingMaxEntries() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (int i = 0; i < 12; i++) {
                zos.putNextEntry(new ZipEntry("file-" + i + ".txt"));
                zos.write(("item " + i).getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }

        assertThatThrownBy(() -> engine.extract(baos.toByteArray(), "many-entries.zip"))
                .isInstanceOf(DocumentExtractionException.class)
                .extracting(ex -> ((DocumentExtractionException) ex).getReason())
                .isEqualTo(Reason.MAX_ARCHIVE_ENTRIES_EXCEEDED);
    }

    private static byte[] createZipWithSingleEntry(String entryName, String text) throws IOException {
        return createZipWithBinaryEntry(entryName, text.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] createZipWithBinaryEntry(String entryName, byte[] data) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry(entryName));
            zos.write(data);
            zos.closeEntry();
        }
        return baos.toByteArray();
    }
}
