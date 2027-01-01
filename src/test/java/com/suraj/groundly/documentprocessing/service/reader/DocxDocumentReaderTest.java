package com.suraj.groundly.documentprocessing.service.reader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class DocxDocumentReaderTest {

    private static final DocumentReadContext CONTEXT =
            new DocumentReadContext("a.docx", "type", "bucket", "key", "sum", "en");
    private static final String BODY =
            "<w:document xmlns:w=\""
                    + DocxDocumentReader.WORD_NAMESPACE
                    + "\"><w:body>%s</w:body></w:document>";

    private final DocxDocumentReader reader = new DocxDocumentReader();

    @Test
    void readsParagraphsTabsAndLineBreaks() throws IOException {
        String xml =
                BODY.formatted(
                        "<w:p><w:r><w:t>Hello</w:t><w:tab/><w:t>world</w:t></w:r></w:p>"
                                + "<w:p><w:pPr><w:jc w:val=\"center\"/></w:pPr>"
                                + "<w:r><w:t>Line</w:t><w:br/><w:t>two</w:t><w:cr/></w:r></w:p>");

        ReadDocument read = reader.read(docx(xml), CONTEXT);

        assertThat(read.text()).isEqualTo("Hello\tworld\nLine\ntwo\n\n");
        assertThat(read.metadata()).containsEntry("format", "DOCX");
        assertThat(reader.formats()).containsExactly(DocumentFormat.DOCX);
    }

    @Test
    void anArchiveWithoutTheDocumentPartIsNotAWordFile() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("other.xml"));
            zip.write("<x/>".getBytes(StandardCharsets.UTF_8));
        }

        var input = new ByteArrayInputStream(bytes.toByteArray());

        assertThatThrownBy(() -> reader.read(input, CONTEXT))
                .isInstanceOf(DocumentReadException.class)
                .hasMessageContaining("not a Word document");
    }

    @Test
    void anArchiveWithTooManyPartsIsRefused() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (int i = 0; i <= DocxDocumentReader.MAX_ENTRIES; i++) {
                zip.putNextEntry(new ZipEntry("part-" + i));
            }
        }

        var input = new ByteArrayInputStream(bytes.toByteArray());

        assertThatThrownBy(() -> reader.read(input, CONTEXT))
                .isInstanceOf(DocumentReadException.class)
                .hasMessageContaining("too many parts");
    }

    @Test
    void externalEntitiesAreNotLoaded() throws IOException {
        String xml =
                "<?xml version=\"1.0\"?><!DOCTYPE d [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                        + BODY.formatted("<w:p><w:r><w:t>&x;</w:t></w:r></w:p>");
        var input = docx(xml);

        assertThatThrownBy(() -> reader.read(input, CONTEXT))
                .isInstanceOf(DocumentReadException.class);
    }

    @Test
    void brokenXmlIsAReadError() throws IOException {
        var input = docx("<w:document");

        assertThatThrownBy(() -> reader.read(input, CONTEXT))
                .isInstanceOf(DocumentReadException.class)
                .hasMessageContaining("Unable to read Word document");
    }

    static ByteArrayInputStream docx(String documentXml) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zip.write("<Types/>".getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry(DocxDocumentReader.DOCUMENT_PART));
            zip.write(documentXml.getBytes(StandardCharsets.UTF_8));
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
