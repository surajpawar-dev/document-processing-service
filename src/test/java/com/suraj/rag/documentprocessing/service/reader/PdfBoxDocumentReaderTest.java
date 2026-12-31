package com.suraj.rag.documentprocessing.service.reader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.suraj.rag.documentprocessing.exception.DocumentReadException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

class PdfBoxDocumentReaderTest {

    private static final DocumentReadContext CONTEXT =
            new DocumentReadContext("a.pdf", "application/pdf", "bucket", "key", "sum", "en");

    private final PdfBoxDocumentReader reader = new PdfBoxDocumentReader();

    @Test
    void readsEachPageWithItsNumber() throws IOException {
        ReadDocument read = reader.read(pdf("First page text", "Second page text"), CONTEXT);

        assertThat(read.pages()).extracting(ReadPage::pageNumber).containsExactly(1, 2);
        assertThat(read.pages().get(0).text()).contains("First page text");
        assertThat(read.pages().get(1).text()).contains("Second page text");
        assertThat(read.text()).contains("First page text").contains("Second page text");
        assertThat(read.metadata()).containsEntry("pageCount", 2).containsEntry("format", "PDF");
    }

    @Test
    void aFileThatIsNotAPdfIsAReadError() {
        var input = new ByteArrayInputStream("not a pdf".getBytes());

        assertThatThrownBy(() -> reader.read(input, CONTEXT))
                .isInstanceOf(DocumentReadException.class);
    }

    static ByteArrayInputStream pdf(String... pageTexts) throws IOException {
        try (var document = new PDDocument()) {
            var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String pageText : pageTexts) {
                var page = new PDPage();
                document.addPage(page);
                try (var content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(font, 12);
                    content.newLineAtOffset(72, 700);
                    content.showText(pageText);
                    content.endText();
                }
            }
            var bytes = new ByteArrayOutputStream();
            document.save(bytes);
            return new ByteArrayInputStream(bytes.toByteArray());
        }
    }
}
