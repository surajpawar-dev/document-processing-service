package com.suraj.groundly.documentprocessing.service.reader;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeTraversor;
import org.jsoup.select.NodeVisitor;
import org.springframework.stereotype.Component;

/**
 * Reads the visible text of an HTML page. Scripts, styles and other parts a reader never sees are
 * left out, and block elements such as paragraphs and headings start a new line.
 */
@Component
public class HtmlDocumentReader implements DocumentReader {

    private static final String HIDDEN_ELEMENTS = "script, style, noscript, template, svg, head";
    private static final String LINE_BREAK = "br";

    @Override
    public Set<DocumentFormat> formats() {
        return Set.of(DocumentFormat.HTML);
    }

    @Override
    public ReadDocument read(InputStream inputStream, DocumentReadContext context) {
        try {
            var page = Jsoup.parse(inputStream, null, "");
            String title = page.title();
            page.select(HIDDEN_ELEMENTS).remove();
            var text = new StringBuilder();
            NodeTraversor.traverse(new TextCollector(text), page.body());
            Map<String, Object> metadata = new HashMap<>();
            metadata.put(ApplicationConstants.METADATA_FORMAT, DocumentFormat.HTML.name());
            if (!title.isBlank()) {
                metadata.put(ApplicationConstants.METADATA_TITLE, title);
            }
            return new ReadDocument(text.toString(), List.of(), Map.copyOf(metadata));
        } catch (IOException ex) {
            throw new DocumentReadException("Unable to read HTML document", ex);
        }
    }

    private record TextCollector(StringBuilder text) implements NodeVisitor {

        @Override
        public void head(Node node, int depth) {
            if (node instanceof TextNode textNode) {
                text.append(textNode.text());
            } else if (node instanceof Element element
                    && (element.isBlock() || LINE_BREAK.equals(element.normalName()))) {
                newLine();
            }
        }

        @Override
        public void tail(Node node, int depth) {
            if (node instanceof Element element && element.isBlock()) {
                newLine();
            }
        }

        private void newLine() {
            if (!text.isEmpty() && text.charAt(text.length() - 1) != '\n') {
                text.append('\n');
            }
        }
    }
}
