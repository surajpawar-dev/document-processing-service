package com.suraj.groundly.documentprocessing.service.reader;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Reads plain text and Markdown files as UTF-8. Markdown is kept as written. */
@Component
public class PlainTextDocumentReader implements DocumentReader {

    @Override
    public Set<DocumentFormat> formats() {
        return Set.of(DocumentFormat.TEXT, DocumentFormat.MARKDOWN);
    }

    @Override
    public ReadDocument read(InputStream inputStream, DocumentReadContext context) {
        try {
            String text = TextDecoder.utf8(inputStream.readAllBytes());
            String format =
                    DocumentFormat.fromFileName(context.fileName())
                            .orElse(DocumentFormat.TEXT)
                            .name();
            return new ReadDocument(
                    text, List.of(), Map.of(ApplicationConstants.METADATA_FORMAT, format));
        } catch (IOException ex) {
            throw new DocumentReadException("Unable to read text document", ex);
        }
    }
}
