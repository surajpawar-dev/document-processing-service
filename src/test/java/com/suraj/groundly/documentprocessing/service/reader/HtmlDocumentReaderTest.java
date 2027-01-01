package com.suraj.groundly.documentprocessing.service.reader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class HtmlDocumentReaderTest {

    private static final DocumentReadContext CONTEXT =
            new DocumentReadContext("a.html", "text/html", "bucket", "key", "sum", "en");

    private final HtmlDocumentReader reader = new HtmlDocumentReader();

    @Test
    void keepsVisibleTextWithLineBreaksAndDropsScriptsAndStyles() {
        String html =
                "<html><head><title>Guide</title><style>p{}</style></head><body>"
                        + "<h1>Setup</h1><p>Install <b>Java</b> first.<br>Then run it.</p>"
                        + "<script>alert(1)</script><ul><li>One</li><li>Two</li></ul></body></html>";

        ReadDocument read = reader.read(stream(html), CONTEXT);

        assertThat(read.text()).isEqualTo("Setup\nInstall Java first.\nThen run it.\nOne\nTwo\n");
        assertThat(read.metadata()).containsEntry("format", "HTML").containsEntry("title", "Guide");
    }

    @Test
    void aPageWithoutATitleHasNoTitleMetadata() {
        ReadDocument read = reader.read(stream("<p>Only text</p>"), CONTEXT);

        assertThat(read.text()).isEqualTo("Only text\n");
        assertThat(read.metadata()).doesNotContainKey("title");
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

        assertThatThrownBy(() -> reader.read(broken, CONTEXT))
                .isInstanceOf(DocumentReadException.class);
    }

    private static ByteArrayInputStream stream(String html) {
        return new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8));
    }
}
