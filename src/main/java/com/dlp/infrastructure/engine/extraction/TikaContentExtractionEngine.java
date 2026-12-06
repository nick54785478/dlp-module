package com.dlp.infrastructure.engine.extraction;

import com.dlp.application.shared.dto.ExtractedContentGottenResult;
import com.dlp.application.shared.exception.DocumentExtractionException;
import com.dlp.application.shared.exception.DocumentExtractionException.Reason;
import com.dlp.infrastructure.engine.extraction.model.ExtractionSecurityLimits;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.apache.tika.exception.WriteLimitReachedException;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.xml.sax.SAXException;

/**
 * 檔案內容擷取與真實格式辨識引擎（Apache Tika 4.2.0 + ZIP Bomb 安全防護）。
 * <p>
 * <strong>核心安全設計</strong>：
 * <ol>
 *   <li><strong>Magic Bytes 優先辨識</strong>：優先以位元組特徵偵測真實 MIME 類型，徹底防範將 PDF／ZIP／文字檔偽裝為
 *       {@code .jpg}、{@code .png} 等假副檔名繞過檢查；僅於偵測為通用容器（{@code application/zip}）時，
 *       才允許依檔名細分為合法 OOXML／ODF 辦公文件格式。</li>
 *   <li><strong>多層安全上限</strong>：強制執行單檔體積上限、壓縮遞迴深度上限、條目總數上限、解壓縮累計體積上限、
 *       膨脹比率（ZIP Bomb）防護與抽取字數上限，避免惡意檔案導致記憶體耗盡（OOM）或阻斷服務。</li>
 * </ol>
 */
public class TikaContentExtractionEngine {

    /**
     * 通用 ZIP 壓縮容器 MIME 類型識別字串（需啟動遞迴解壓與 ZIP Bomb 安全防護）
     */
    private static final String MIME_ZIP = "application/zip";

    /**
     * 無法僅靠 Magic Bytes 辨識時回傳之通用二進位串流 MIME 類型
     */
    private static final String MIME_OCTET_STREAM = "application/octet-stream";

    /**
     * 允許自通用 ZIP 容器依檔名細分之合法容器型文件 MIME 前綴白名單（OOXML、ODF、EPUB）；
     * 藉此避免 Office 文件被誤當成一般 ZIP，同時阻斷假副檔名（如 {@code .jpg}）覆蓋真實格式
     */
    private static final List<String> CONTAINER_DOCUMENT_PREFIXES = List.of(
            "application/vnd.openxmlformats-officedocument.",
            "application/vnd.oasis.opendocument.",
            "application/epub+zip"
    );

    /**
     * 檔案大小、抽字配額、壓縮深度與 ZIP Bomb 膨脹比率安全上限設定
     */
    private final ExtractionSecurityLimits limits;

    /**
     * Apache Tika 門面元件（主要用於 Magic Bytes 真實 MIME 類型偵測）
     */
    private final Tika tika;

    /**
     * Apache Tika 4.2.0 自動格式解析器（支援 PDF、Office、HTML、Email、純文字等標準文件抽字）
     */
    private final AutoDetectParser autoDetectParser;

    /**
     * 建立 Apache Tika 內容擷取與安全防護引擎。
     *
     * @param limits 檔案大小、壓縮深度與 ZIP Bomb 安全上限設定
     */
    public TikaContentExtractionEngine(ExtractionSecurityLimits limits) {
        this.limits = Objects.requireNonNull(limits, "limits must not be null");
        this.tika = new Tika();
        this.autoDetectParser = new AutoDetectParser();
    }

    /**
     * 辨識檔案真實 MIME 類型並安全抽取可掃描之純文字內容與中繼資料。
     *
     * @param rawContent 檔案原始位元組陣列
     * @param fileName   原始檔名（僅供 OOXML 等容器型文件輔助辨識，不可覆蓋 Magic Bytes 真實格式）
     * @return 包含真實 MIME、純文字與中繼資料的擷取結果 DTO
     * @throws DocumentExtractionException 當檔案為空、超限、疑似 ZIP Bomb 或解析失敗時拋出
     */
    public ExtractedContentGottenResult extract(byte[] rawContent, String fileName) {
        // 步驟 1：前置防禦檢核（攔截空檔案與超過單檔體積上限之檔案，避免無謂記憶體配置）
        if (rawContent == null || rawContent.length == 0) {
            throw new DocumentExtractionException(Reason.EMPTY_DOCUMENT, "Document content must not be empty");
        }
        if (rawContent.length > limits.maxFileSizeBytes()) {
            throw new DocumentExtractionException(
                    Reason.FILE_TOO_LARGE,
                    "Document size " + rawContent.length + " bytes exceeds limit " + limits.maxFileSizeBytes() + " bytes"
            );
        }

        // 步驟 2：優先依 Magic Bytes 辨識真實 MIME 類型，並建立基礎檔案中繼資料
        String detectedMimeType = detectTrueMimeType(rawContent, fileName);
        Map<String, String> metadataMap = new LinkedHashMap<>();
        metadataMap.put("detectedMimeType", detectedMimeType);
        metadataMap.put("originalSizeBytes", String.valueOf(rawContent.length));
        if (fileName != null && !fileName.isBlank()) {
            metadataMap.put("fileName", fileName.trim());
        }

        // 步驟 3：分流抽取文字 — 一般 ZIP 走遞迴安全解壓防線，其餘文件交由 Tika AutoDetectParser 解析
        String extractedText;
        if (MIME_ZIP.equals(detectedMimeType)) {
            ArchiveExtractionTracker tracker = new ArchiveExtractionTracker(rawContent.length);
            StringBuilder buffer = new StringBuilder();
            extractZipRecursively(rawContent, 1, tracker, buffer);
            metadataMap.put("archiveEntryCount", String.valueOf(tracker.entryCount));
            metadataMap.put("archiveUncompressedBytes", String.valueOf(tracker.totalUncompressedBytes));
            extractedText = buffer.toString();
        } else {
            extractedText = parseSingleDocument(rawContent, fileName, limits.maxExtractedChars(), metadataMap);
        }

        return new ExtractedContentGottenResult(
                detectedMimeType,
                extractedText,
                Map.copyOf(metadataMap)
        );
    }

    /**
     * 以 Magic Bytes 為主辨識真實 MIME 類型，防範假副檔名繞過。
     * <p>
     * 僅當 Magic Bytes 為通用 ZIP 容器且檔名指向合法 OOXML／ODF 文件時，才細分為對應文件 MIME；
     * 亦不會因假副檔名（例如將文字檔或 PDF 改名為 {@code .jpg}）而誤判為圖片。
     *
     * @param rawContent 檔案原始位元組
     * @param fileName   原始檔名（選填）
     * @return 真實 MIME 類型字串
     */
    private String detectTrueMimeType(byte[] rawContent, String fileName) {
        // 先純粹依檔案內容位元組（Magic Bytes）偵測，完全不採信外部傳入之副檔名
        String contentBasedMime = tika.detect(rawContent);
        if (fileName != null && !fileName.isBlank()) {
            if (MIME_ZIP.equals(contentBasedMime)) {
                // OOXML / ODF / EPUB 本質為 ZIP 容器；僅在細分結果命中合法白名單前綴時才接受檔名提示
                String refined = tika.detect(rawContent, fileName);
                for (String allowedPrefix : CONTAINER_DOCUMENT_PREFIXES) {
                    if (refined.startsWith(allowedPrefix)) {
                        return refined;
                    }
                }
            } else if (MIME_OCTET_STREAM.equals(contentBasedMime)) {
                // 僅當 Magic Bytes 完全無法判別（application/octet-stream）時，才允許輔以檔名推斷格式
                return tika.detect(rawContent, fileName);
            }
        }
        return contentBasedMime;
    }

    /**
     * 以嚴格安全上限遞迴展開 ZIP 壓縮檔並抽取內部所有可掃描純文字。
     *
     * @param zipBytes 當前層級之 ZIP 位元組
     * @param depth    當前遞迴層數（最外層為 1）
     * @param tracker  跨層級共用之條目數與解壓縮體積累計追蹤器
     * @param output   累積抽取文字緩衝區
     */
    private void extractZipRecursively(
            byte[] zipBytes,
            int depth,
            ArchiveExtractionTracker tracker,
            StringBuilder output
    ) {
        // 防範多層巢狀壓縮炸彈（Nested Archive Bomb）：超過最大遞迴深度即刻中止
        if (depth > limits.maxArchiveDepth()) {
            throw new DocumentExtractionException(
                    Reason.MAX_NESTING_DEPTH_EXCEEDED,
                    "Archive nesting depth " + depth + " exceeds max limit " + limits.maxArchiveDepth()
            );
        }

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                processZipEntry(zis, entry, depth, tracker, output);
            }
        } catch (IOException ex) {
            throw new DocumentExtractionException(
                    Reason.EXTRACTION_FAILED,
                    "Failed to read ZIP archive: " + ex.getMessage(),
                    ex
            );
        }
    }

    /**
     * 處理單一 ZIP 壓縮條目：檢核條目數上限、安全解壓讀取並依真實格式決定遞迴展開或抽取文字。
     *
     * @param zis     指向當前條目之壓縮輸入串流
     * @param entry   當前壓縮檔條目中繼資料
     * @param depth   當前壓縮遞迴層數
     * @param tracker 跨層級共用之安全上限追蹤器
     * @param output  累積抽取文字緩衝區
     * @throws IOException 讀取或關閉壓縮條目失敗時拋出
     */
    private void processZipEntry(
            ZipInputStream zis,
            ZipEntry entry,
            int depth,
            ArchiveExtractionTracker tracker,
            StringBuilder output
    ) throws IOException {
        // 目錄條目不含檔案內容，關閉後直接跳過
        if (entry.isDirectory()) {
            zis.closeEntry();
            return;
        }
        // 跨層級累計檔案條目數，防範包含數萬個微小空檔的條目洪水攻擊
        tracker.entryCount++;
        if (tracker.entryCount > limits.maxArchiveEntries()) {
            throw new DocumentExtractionException(
                    Reason.MAX_ARCHIVE_ENTRIES_EXCEEDED,
                    "Archive entry count exceeds max limit " + limits.maxArchiveEntries()
            );
        }

        // 以分塊方式邊解壓邊檢查總體積與膨脹比率，完成後立即關閉當前條目
        byte[] entryBytes = readEntrySafely(zis, entry.getName(), tracker);
        zis.closeEntry();

        // 若條目為空或整檔抽取字元配額已滿，略過後續解析以節省資源
        if (entryBytes.length == 0 || output.length() >= limits.maxExtractedChars()) {
            return;
        }

        // 依解壓後之真實 Magic Bytes 判斷：若為巢狀 ZIP 則深度 +1 遞迴，否則執行單檔抽字
        String entryMime = detectTrueMimeType(entryBytes, entry.getName());
        if (MIME_ZIP.equals(entryMime)) {
            extractZipRecursively(entryBytes, depth + 1, tracker, output);
        } else {
            appendExtractedEntryText(entryBytes, entry.getName(), output);
        }
    }

    /**
     * 解析非壓縮檔類型的 ZIP 內部條目，並在字元配額內將抽取文字附加至輸出緩衝區。
     *
     * @param entryBytes 單一內部條目之原始位元組
     * @param entryName  內部條目名稱（供 Tika 格式輔助參考）
     * @param output     累積抽取文字緩衝區
     */
    private void appendExtractedEntryText(byte[] entryBytes, String entryName, StringBuilder output) {
        int remaining = limits.maxExtractedChars() - output.length();
        if (remaining <= 0) {
            return;
        }
        String entryText = parseSingleDocument(entryBytes, entryName, remaining, null);
        if (entryText.isBlank()) {
            return;
        }
        // 多檔案抽取結果以換行分隔，避免相鄰檔案的頭尾字元黏合造成誤判或漏判
        if (!output.isEmpty()) {
            output.append('\n');
        }
        int copyLength = Math.min(entryText.length(), remaining);
        output.append(entryText, 0, copyLength);
    }

    /**
     * 以串流分塊方式讀取單一壓縮檔條目，於解壓過程中即時攔截超量體積與 ZIP Bomb 高膨脹比率。
     *
     * @param zis       目前指向目標條目之 {@link ZipInputStream}
     * @param entryName 條目名稱（供錯誤訊息定位）
     * @param tracker   全域壓縮安全追蹤器
     * @return 安全讀取後之條目位元組
     * @throws IOException 讀取壓縮串流失敗時拋出
     */
    private byte[] readEntrySafely(
            ZipInputStream zis,
            String entryName,
            ArchiveExtractionTracker tracker
    ) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int bytesRead;
        while ((bytesRead = zis.read(buffer)) != -1) {
            tracker.totalUncompressedBytes += bytesRead;
            // 防護 1：累計解壓總體積不可超過安全上限，避免記憶體耗盡（OOM）
            if (tracker.totalUncompressedBytes > limits.maxUncompressedArchiveBytes()) {
                throw new DocumentExtractionException(
                        Reason.ZIP_BOMB_DETECTED,
                        "Uncompressed archive size exceeds limit " + limits.maxUncompressedArchiveBytes()
                                + " bytes while reading entry: " + entryName
                );
            }
            // 防護 2：累計解壓量達起檢門檻後，檢查相對最外層壓縮檔之膨脹倍數，攔截高壓縮比 ZIP Bomb
            if (tracker.totalUncompressedBytes >= limits.minBytesForRatioCheck()) {
                double ratio = (double) tracker.totalUncompressedBytes / Math.max(1L, tracker.rootCompressedBytes);
                if (ratio > limits.maxCompressionRatio()) {
                    throw new DocumentExtractionException(
                            Reason.ZIP_BOMB_DETECTED,
                            String.format(
                                    "Suspicious archive compression ratio (%.1fx > %.1fx) detected at entry: %s",
                                    ratio, limits.maxCompressionRatio(), entryName
                            )
                    );
                }
            }
            out.write(buffer, 0, bytesRead);
        }
        return out.toByteArray();
    }

    /**
     * 使用 Apache Tika 4.2.0 {@link AutoDetectParser} 抽取單一文件內容，並強制套用最大抽取字元上限。
     *
     * @param bytes       單一文件原始位元組
     * @param fileName    檔名（選填，寫入 Tika Metadata 供解析器參考）
     * @param charLimit   本次允許抽取之最大字元數
     * @param metadataOut 可選之中繼資料輸出 Map（若不需蒐集可傳入 {@code null}）
     * @return 抽取後之純文字內容
     */
    private String parseSingleDocument(
            byte[] bytes,
            String fileName,
            int charLimit,
            Map<String, String> metadataOut
    ) {
        Metadata metadata = new Metadata();
        if (fileName != null && !fileName.isBlank()) {
            metadata.set(TikaCoreProperties.RESOURCE_NAME_KEY, fileName);
        }
        // BodyContentHandler(charLimit) 會在抽取字數達標時拋出 WriteLimitReachedException 強制截斷
        BodyContentHandler handler = new BodyContentHandler(charLimit);
        ParseContext parseContext = new ParseContext();

        // Tika 4.2.0 AutoDetectParser.parse 要求使用 TikaInputStream 包裝來源位元組
        try (TikaInputStream tikaStream = TikaInputStream.get(bytes, metadata)) {
            autoDetectParser.parse(tikaStream, handler, metadata, parseContext);
        } catch (SAXException ex) {
            if (!WriteLimitReachedException.isWriteLimitReached(ex)) {
                throw new DocumentExtractionException(
                        Reason.EXTRACTION_FAILED,
                        "Failed to parse document XML/SAX stream: " + ex.getMessage(),
                        ex
                );
            }
            // 達到最大字元上限屬預期防護行為，保留已擷取之安全長度文字繼續進行掃描
            if (metadataOut != null) {
                metadataOut.put("truncated", "true");
            }
        } catch (IOException | TikaException ex) {
            throw new DocumentExtractionException(
                    Reason.EXTRACTION_FAILED,
                    "Failed to extract text from document: " + ex.getMessage(),
                    ex
            );
        }

        // 若呼叫端有提供輸出 Map，補充擷取文件標題與建立者等標準中繼資料
        if (metadataOut != null) {
            String title = metadata.get(TikaCoreProperties.TITLE);
            if (title != null && !title.isBlank()) {
                metadataOut.put("title", title);
            }
            String creator = metadata.get(TikaCoreProperties.CREATOR);
            if (creator != null && !creator.isBlank()) {
                metadataOut.put("creator", creator);
            }
        }
        return handler.toString().trim();
    }

    /**
     * 單次壓縮檔遞迴展開過程的跨層級狀態追蹤器。
     * <p>
     * 集中累計所有巢狀層級的總條目數與總解壓縮位元組數，並保留最外層原始壓縮檔體積，
     * 供 {@link #readEntrySafely(ZipInputStream, String, ArchiveExtractionTracker)} 即時計算膨脹比率。
     */
    private static final class ArchiveExtractionTracker {

        /** 最外層原始壓縮檔大小（bytes），作為膨脹比率計算分母 */
        private final long rootCompressedBytes;

        /** 已處理之累計檔案條目數（跨所有巢狀層級） */
        private int entryCount;

        /** 已解壓縮之累計總位元組數（跨所有巢狀層級） */
        private long totalUncompressedBytes;

        private ArchiveExtractionTracker(long rootCompressedBytes) {
            this.rootCompressedBytes = rootCompressedBytes;
        }
    }
}
