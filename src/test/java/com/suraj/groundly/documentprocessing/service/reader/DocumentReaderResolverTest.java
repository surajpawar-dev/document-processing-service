package com.suraj.groundly.documentprocessing.service.reader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentReaderResolverTest {

    private final PdfBoxDocumentReader pdf =
            new PdfBoxDocumentReader(PdfBoxDocumentReaderTest.ocr(false, null));
    private final PlainTextDocumentReader text = new PlainTextDocumentReader();
    private final DocumentReaderResolver resolver =
            new DocumentReaderResolver(
                    List.of(pdf, text, new HtmlDocumentReader(), new DocxDocumentReader()));

    @Test
    void picksTheReaderForEachFormat() {
        assertThat(resolver.resolve(resolver.formatOf("A.PDF"))).isSameAs(pdf);
        assertThat(resolver.resolve(resolver.formatOf("notes.markdown"))).isSameAs(text);
        assertThat(resolver.resolve(DocumentFormat.HTML)).isInstanceOf(HtmlDocumentReader.class);
        assertThat(resolver.resolve(DocumentFormat.DOCX)).isInstanceOf(DocxDocumentReader.class);
    }

    @Test
    void anUnknownFileNameOrAMissingReaderIsAReadError() {
        var onlyPdf = new DocumentReaderResolver(List.of(pdf));

        assertThatThrownBy(() -> resolver.formatOf("tool.exe"))
                .isInstanceOf(DocumentReadException.class);
        assertThatThrownBy(() -> resolver.formatOf(null)).isInstanceOf(DocumentReadException.class);
        assertThatThrownBy(() -> onlyPdf.resolve(DocumentFormat.HTML))
                .isInstanceOf(DocumentReadException.class);
    }

    @Test
    void twoReadersForOneFormatIsAMistake() {
        var readers =
                List.<DocumentReader>of(
                        pdf, new PdfBoxDocumentReader(PdfBoxDocumentReaderTest.ocr(false, null)));

        assertThatThrownBy(() -> new DocumentReaderResolver(readers))
                .isInstanceOf(IllegalStateException.class);
    }
}
