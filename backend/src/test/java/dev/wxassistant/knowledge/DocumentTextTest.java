package dev.wxassistant.knowledge;

import dev.wxassistant.ApiException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentTextTest {
    @Test
    void extractsMarkdownAsUtf8WithItsOriginalHeadings() {
        var content = "# 杭州旅行\n\n西湖景区适合步行。";
        var parts = DocumentText.extract("guide.md", content.getBytes(StandardCharsets.UTF_8));
        assertThat(parts).containsExactly(new DocumentText.Part("第 1 段", content));
    }

    @Test
    void rejectsOversizedExtractedTextBeforeItCanBeIndexed() {
        var content = "a".repeat(300_001).getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> DocumentText.extract("guide.txt", content))
                .isInstanceOfSatisfying(ApiException.class, error -> {
                    assertThat(error.status()).isEqualTo(422);
                    assertThat(error.getMessage()).contains("30 万字符");
                });
    }

    @Test
    void citesActualPdfPagesAndKeepsPagesSeparate() throws IOException {
        try (var pdf = new PDDocument(); var output = new ByteArrayOutputStream()) {
            appendPage(pdf, "First itinerary page.");
            appendPage(pdf, "Second itinerary page.");
            pdf.save(output);
            var parts = DocumentText.extract("guide.pdf", output.toByteArray());
            assertThat(parts).containsExactly(
                    new DocumentText.Part("第 1 页 · 第 1 段", "First itinerary page."),
                    new DocumentText.Part("第 2 页 · 第 1 段", "Second itinerary page."));
        }
    }

    @Test
    void extractsDocxTextWithChineseCharacters() throws IOException {
        try (var document = new XWPFDocument(); var output = new ByteArrayOutputStream()) {
            document.createParagraph().createRun().setText("西湖景区适合步行。");
            document.write(output);
            var parts = DocumentText.extract("guide.docx", output.toByteArray());
            assertThat(parts).containsExactly(new DocumentText.Part("第 1 段", "西湖景区适合步行。"));
        }
    }

    private void appendPage(PDDocument pdf, String text) throws IOException {
        var page = new PDPage();
        pdf.addPage(page);
        try (var content = new PDPageContentStream(pdf, page)) {
            content.beginText();
            content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
            content.newLineAtOffset(40, 720);
            content.showText(text);
            content.endText();
        }
    }
}
