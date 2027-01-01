package com.suraj.groundly.documentprocessing.service.reader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import com.suraj.groundly.documentprocessing.properties.OcrProperties;
import com.suraj.groundly.documentprocessing.service.reader.ocr.OcrEngine;
import com.suraj.groundly.documentprocessing.service.reader.ocr.OcrException;
import com.suraj.groundly.documentprocessing.service.reader.ocr.PdfPageOcr;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

class PdfBoxDocumentReaderTest {

    private static final DocumentReadContext CONTEXT =
            new DocumentReadContext("a.pdf", "application/pdf", "bucket", "key", "sum", "en");

    private final PdfBoxDocumentReader reader =
            new PdfBoxDocumentReader(ocr(true, image -> "unused"));

    @Test
    void readsEachPageWithItsNumber() throws IOException {
        ReadDocument read =
                reader.read(
                        pdf("First page text of the handbook", "Second page text of the handbook"),
                        CONTEXT);

        assertThat(read.pages()).extracting(ReadPage::pageNumber).containsExactly(1, 2);
        assertThat(read.pages().get(0).text()).contains("First page text of the handbook");
        assertThat(read.pages().get(1).text()).contains("Second page text of the handbook");
        assertThat(read.text())
                .contains("First page text of the handbook")
                .contains("Second page text of the handbook");
        assertThat(read.metadata())
                .containsEntry("pageCount", 2)
                .containsEntry("format", "PDF")
                .containsEntry("ocrPages", 0);
    }

    @Test
    void aFileThatIsNotAPdfIsAReadError() {
        var input = new ByteArrayInputStream("not a pdf".getBytes());

        assertThatThrownBy(() -> reader.read(input, CONTEXT))
                .isInstanceOf(DocumentReadException.class);
    }

    @Test
    void aPageWithoutTextIsReadWithOcr() throws IOException {
        var scanned = new PdfBoxDocumentReader(ocr(true, image -> "Scanned invoice total 40"));

        ReadDocument read = scanned.read(pdf("Typed page with enough text", ""), CONTEXT);

        assertThat(read.pages().get(0).text()).contains("Typed page with enough text");
        assertThat(read.pages().get(1).text()).isEqualTo("Scanned invoice total 40");
        assertThat(read.metadata()).containsEntry("ocrPages", 1);
    }

    @Test
    void afterOneOcrFailureTheRestIsReadWithoutOcr() throws IOException {
        var calls = new AtomicInteger();
        OcrEngine failing =
                image -> {
                    calls.incrementAndGet();
                    throw new OcrException("missing");
                };
        var scanned = new PdfBoxDocumentReader(ocr(true, failing));

        ReadDocument read = scanned.read(pdf("", ""), CONTEXT);

        assertThat(calls).hasValue(1);
        assertThat(read.pages()).extracting(ReadPage::text).allMatch(String::isBlank);
        assertThat(read.metadata()).containsEntry("ocrPages", 0);
    }

    @Test
    void ocrStopsAtThePageLimitAndCanBeTurnedOff() throws IOException {
        var calls = new AtomicInteger();
        OcrEngine counting =
                image -> {
                    calls.incrementAndGet();
                    return "page";
                };
        var properties = new OcrProperties();
        properties.setMaxPages(1);
        var limited = new PdfBoxDocumentReader(new PdfPageOcr(properties, counting));
        var off = new PdfBoxDocumentReader(ocr(false, counting));

        assertThat(limited.read(pdf("", ""), CONTEXT).metadata()).containsEntry("ocrPages", 1);
        assertThat(off.read(pdf(""), CONTEXT).metadata()).containsEntry("ocrPages", 0);
        assertThat(calls).hasValue(1);
    }

    static PdfPageOcr ocr(boolean enabled, OcrEngine engine) {
        var properties = new OcrProperties();
        properties.setEnabled(enabled);
        properties.setDpi(72);
        return new PdfPageOcr(properties, engine);
    }

    static ByteArrayInputStream pdf(String... pageTexts) throws IOException {
        try (var document = new PDDocument()) {
            var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String pageText : pageTexts) {
                var page = new PDPage();
                document.addPage(page);
                try (var content = new PDPageContentStream(document, page)) {
                    if (!pageText.isEmpty()) {
                        content.beginText();
                        content.setFont(font, 12);
                        content.newLineAtOffset(72, 700);
                        content.showText(pageText);
                        content.endText();
                    }
                }
            }
            var bytes = new ByteArrayOutputStream();
            document.save(bytes);
            return new ByteArrayInputStream(bytes.toByteArray());
        }
    }
}
