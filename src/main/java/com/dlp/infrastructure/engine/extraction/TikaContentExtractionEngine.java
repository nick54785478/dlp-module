package com.dlp.infrastructure.engine.extraction;

import com.dlp.application.shared.dto.ExtractedContentGottenResult;
import com.dlp.application.shared.exception.DocumentExtractionException;
import com.dlp.application.shared.exception.DocumentExtractionException.Reason;
import com.dlp.infrastructure.engine.shared.ExtractionSecurityLimits;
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

    private static final String MIME_ZIP = "application/zip";
    private static final String MIME_OCTET_STREAM = "application/octet-stream";
    private static final List<String> CONTAINER_DOCUMENT_PREFIXES = List.of(
            "application/vnd.openxmlformats-officedocument.",
            "application/vnd.oasis.opendocument.",
            "application/epub+zip"
    );

    private final ExtractionSecurityLimits limits;
    private final Tika tika;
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
        if (rawContent == null || rawContent.length == 0) {
            throw new DocumentExtractionException(Reason.EMPTY_DOCUMENT, "Document content must not be empty");
        }
        if (rawContent.length > limits.maxFileSizeBytes()) {
            throw new DocumentExtractionException(
                    Reason.FILE_TOO_LARGE,
                    "Document size " + rawContent.length + " bytes exceeds limit " + limits.maxFileSizeBytes() + " bytes"
            );
        }

        String detectedMimeType = detectTrueMimeType(rawContent, fileName);
        Map<String, String> metadataMap = new LinkedHashMap<>();
        metadataMap.put("detectedMimeType", detectedMimeType);
        metadataMap.put("originalSizeBytes", String.valueOf(rawContent.length));
        if (fileName != null && !fileName.isBlank()) {
            metadataMap.put("fileName", fileName.trim());
        }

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
        String contentBasedMime = tika.detect(rawContent);
        if (fileName != null && !fileName.isBlank()) {
            if (MIME_ZIP.equals(contentBasedMime)) {
                String refined = tika.detect(rawContent, fileName);
                for (String allowedPrefix : CONTAINER_DOCUMENT_PREFIXES) {
                    if (refined.startsWith(allowedPrefix)) {
                        return refined;
                    }
                }
            } else if (MIME_OCTET_STREAM.equals(contentBasedMime)) {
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
        if (depth > limits.maxArchiveDepth()) {
            throw new DocumentExtractionException(
                    Reason.MAX_NESTING_DEPTH_EXCEEDED,
                    "Archive nesting depth " + depth + " exceeds max limit " + limits.maxArchiveDepth()
            );
        }

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    zis.closeEntry();
                    continue;
                }
                tracker.entryCount++;
                if (tracker.entryCount > limits.maxArchiveEntries()) {
                    throw new DocumentExtractionException(
                            Reason.MAX_ARCHIVE_ENTRIES_EXCEEDED,
                            "Archive entry count exceeds max limit " + limits.maxArchiveEntries()
                    );
                }

                byte[] entryBytes = readEntrySafely(zis, entry.getName(), tracker);
                zis.closeEntry();

                if (entryBytes.length == 0 || output.length() >= limits.maxExtractedChars()) {
                    continue;
                }

                String entryMime = detectTrueMimeType(entryBytes, entry.getName());
                if (MIME_ZIP.equals(entryMime)) {
                    extractZipRecursively(entryBytes, depth + 1, tracker, output);
                } else {
                    int remaining = limits.maxExtractedChars() - output.length();
                    if (remaining > 0) {
                        String entryText = parseSingleDocument(entryBytes, entry.getName(), remaining, null);
                        if (!entryText.isBlank()) {
                            if (!output.isEmpty()) {
                                output.append('\n');
                            }
                            if (entryText.length() > remaining) {
                                output.append(entryText, 0, remaining);
                            } else {
                                output.append(entryText);
                            }
                        }
                    }
                }
            }
        } catch (DocumentExtractionException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new DocumentExtractionException(
                    Reason.EXTRACTION_FAILED,
                    "Failed to read ZIP archive: " + ex.getMessage(),
                    ex
            );
        }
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
            if (tracker.totalUncompressedBytes > limits.maxUncompressedArchiveBytes()) {
                throw new DocumentExtractionException(
                        Reason.ZIP_BOMB_DETECTED,
                        "Uncompressed archive size exceeds limit " + limits.maxUncompressedArchiveBytes()
                                + " bytes while reading entry: " + entryName
                );
            }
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
     * @param bytes        單一文件原始位元組
     * @param fileName     檔名（選填，寫入 Tika Metadata 供解析器參考）
     * @param charLimit    本次允許抽取之最大字元數
     * @param metadataOut  可選之中繼資料輸出 Map（若不需蒐集可傳入 {@code null}）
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
        BodyContentHandler handler = new BodyContentHandler(charLimit);
        ParseContext parseContext = new ParseContext();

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

    private static final class ArchiveExtractionTracker {
        private final long rootCompressedBytes;
        private int entryCount;
        private long totalUncompressedBytes;

        private ArchiveExtractionTracker(long rootCompressedBytes) {
            this.rootCompressedBytes = rootCompressedBytes;
        }
    }
}
