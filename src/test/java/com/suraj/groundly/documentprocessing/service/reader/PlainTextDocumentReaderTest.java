package com.suraj.groundly.documentprocessing.service.reader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;

class PlainTextDocumentReaderTest {

    private final PlainTextDocumentReader reader = new PlainTextDocumentReader();

    @Test
    void readsUtf8AndDropsTheByteOrderMark() {
        byte[] bytes = {
            (byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'h', 'i', ' ', (byte) 0xC3, (byte) 0xA9
        };

        ReadDocument read = reader.read(new ByteArrayInputStream(bytes), context("notes.txt"));

        assertThat(read.text()).isEqualTo("hi é");
        assertThat(read.metadata()).containsEntry("format", "TEXT");
    }

    @Test
    void markdownIsKeptAsWritten() {
        byte[] bytes = "# Title\n\n- item".getBytes(java.nio.charset.StandardCharsets.UTF_8);

        ReadDocument read = reader.read(new ByteArrayInputStream(bytes), context("README.md"));

        assertThat(read.text()).isEqualTo("# Title\n\n- item");
        assertThat(read.metadata()).containsEntry("format", "MARKDOWN");
        assertThat(reader.formats())
                .containsExactlyInAnyOrder(DocumentFormat.TEXT, DocumentFormat.MARKDOWN);
    }

    @Test
    void brokenBytesAreReplacedAndAnEmptyFileIsEmpty() {
        byte[] broken = {'a', (byte) 0xFF, 'b'};

        assertThat(reader.read(new ByteArrayInputStream(broken), context("a.txt")).text())
                .isEqualTo("a\uFFFDb");
        assertThat(reader.read(new ByteArrayInputStream(new byte[0]), context("a.txt")).text())
                .isEmpty();
    }

    @Test
    void aStreamThatFailsIsAReadError() {
        InputStream broken =
                new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new IOException("gone");
                    }
                };
        var context = context("a.txt");

        assertThatThrownBy(() -> reader.read(broken, context))
                .isInstanceOf(DocumentReadException.class);
    }

    private static DocumentReadContext context(String fileName) {
        return new DocumentReadContext(fileName, "text/plain", "bucket", "key", "sum", "en");
    }
}
