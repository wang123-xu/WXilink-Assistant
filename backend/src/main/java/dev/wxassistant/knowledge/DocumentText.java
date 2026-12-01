package dev.wxassistant.knowledge;

import dev.wxassistant.ApiException;
import org.apache.tika.exception.TikaException;
import org.apache.tika.exception.WriteLimitReachedException;
import org.apache.tika.extractor.EmbeddedDocumentExtractor;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.parser.Parser;
import org.apache.tika.parser.microsoft.ooxml.OOXMLParser;
import org.apache.tika.parser.pdf.PDFParser;
import org.apache.tika.parser.pdf.PDFParserConfig;
import org.apache.tika.parser.txt.TXTParser;
import org.apache.tika.sax.BodyContentHandler;
import org.apache.tika.sax.WriteOutContentHandler;
import org.xml.sax.Attributes;
import org.xml.sax.ContentHandler;
import org.xml.sax.SAXException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class DocumentText {
    private static final Set<String> SUPPORTED = Set.of("pdf", "docx", "txt", "md", "markdown");
    private static final int MAX_EXTRACTED_CHARACTERS = 300_000;
    private static final int CHUNK_CHARACTERS = 850;
    private static final int OVERLAP_CHARACTERS = 100;
    private static final char[] PAGE_BREAK = {'\f'};

    private DocumentText() {}

    static boolean supports(String title) {
        return SUPPORTED.contains(extension(title));
    }

    static List<Part> extract(String title, byte[] file) {
        String extension = extension(title);
        boolean pdf = "pdf".equals(extension);
        Parser parser = switch (extension) {
            case "pdf" -> new PDFParser();
            case "docx" -> new OOXMLParser();
            case "txt", "md", "markdown" -> new TXTParser();
            default -> throw new ApiException(400, "请选择 PDF、DOCX、TXT 或 Markdown 文件。");
        };
        var metadata = new Metadata();
        metadata.set(TikaCoreProperties.RESOURCE_NAME_KEY, title);
        var context = new ParseContext();
        context.set(EmbeddedDocumentExtractor.class, new EmbeddedDocumentExtractor() {
            @Override
            public boolean shouldParseEmbedded(Metadata embeddedMetadata) {
                return false;
            }

            @Override
            public void parseEmbedded(InputStream stream, ContentHandler handler, Metadata embeddedMetadata,
                                      boolean outputHtml) {
                // Only the text of the uploaded document is indexed.
            }
        });
        if (pdf) {
            var config = new PDFParserConfig();
            config.setOcrStrategy(PDFParserConfig.OCR_STRATEGY.NO_OCR);
            config.setExtractAcroFormContent(false);
            config.setExtractActions(false);
            config.setExtractInlineImages(false);
            context.set(PDFParserConfig.class, config);
        }
        var output = new WriteOutContentHandler(MAX_EXTRACTED_CHARACTERS);
        var body = new BodyContentHandler(output) {
            private boolean firstPage = true;

            @Override
            public void startElement(String namespace, String localName, String qName, Attributes attributes)
                    throws SAXException {
                super.startElement(namespace, localName, qName, attributes);
                if (pdf && "div".equals(localName) && "page".equals(attributes.getValue("class"))) {
                    if (!firstPage) {
                        characters(PAGE_BREAK, 0, PAGE_BREAK.length);
                    }
                    firstPage = false;
                }
            }
        };
        try {
            parser.parse(new ByteArrayInputStream(file), body, metadata, context);
        } catch (IOException | SAXException | TikaException e) {
            if (WriteLimitReachedException.isWriteLimitReached(e)) {
                throw new ApiException(422, "正文超过 30 万字符，请拆分后重新上传。");
            }
            throw new ApiException(422, "无法提取正文，请确认文件格式正确且未加密。");
        }
        String content = output.toString();
        if (!pdf && content.indexOf('\0') >= 0) {
            throw new ApiException(422, "无法提取正文，请确认文件格式正确。");
        }
        List<Part> parts = new ArrayList<>();
        String[] sections = pdf ? content.split("\\f", -1) : new String[]{content};
        for (int section = 0; section < sections.length; section++) {
            String text = sections[section].replace("\r\n", "\n").replace('\r', '\n').strip();
            split(text, pdf ? "第 " + (section + 1) + " 页 · " : "", parts);
        }
        if (parts.isEmpty()) {
            throw new ApiException(422, pdf ? "未提取到 PDF 正文，请上传带文字层的 PDF。" : "文件中没有可检索的正文。");
        }
        return parts;
    }

    private static void split(String text, String page, List<Part> parts) {
        int segment = 1;
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + CHUNK_CHARACTERS, text.length());
            if (end < text.length()) {
                int boundary = text.lastIndexOf('\n', end - 1);
                if (boundary > start + CHUNK_CHARACTERS / 2) {
                    end = boundary + 1;
                }
                if (Character.isHighSurrogate(text.charAt(end - 1))) {
                    end--;
                }
            }
            String excerpt = text.substring(start, end).strip();
            if (!excerpt.isBlank()) {
                parts.add(new Part(page + "第 " + segment++ + " 段", excerpt));
            }
            if (end == text.length()) {
                break;
            }
            start = end - OVERLAP_CHARACTERS;
            if (Character.isLowSurrogate(text.charAt(start))) {
                start++;
            }
        }
    }

    private static String extension(String title) {
        int dot = title.lastIndexOf('.');
        return dot < 0 ? "" : title.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    record Part(String location, String excerpt, String sourceTitle, String sourceUrl) {
        Part(String location, String excerpt) {
            this(location, excerpt, null, null);
        }
    }
}
