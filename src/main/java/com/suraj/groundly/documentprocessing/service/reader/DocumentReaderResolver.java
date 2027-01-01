package com.suraj.groundly.documentprocessing.service.reader;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Picks the reader for a file from its name. */
@Component
public class DocumentReaderResolver {

    private final Map<DocumentFormat, DocumentReader> readers = new EnumMap<>(DocumentFormat.class);

    public DocumentReaderResolver(List<DocumentReader> documentReaders) {
        for (DocumentReader reader : documentReaders) {
            for (DocumentFormat format : reader.formats()) {
                if (readers.putIfAbsent(format, reader) != null) {
                    throw new IllegalStateException("More than one reader for " + format);
                }
            }
        }
    }

    public DocumentFormat formatOf(String fileName) {
        return DocumentFormat.fromFileName(fileName)
                .orElseThrow(
                        () ->
                                new DocumentReadException(
                                        ApplicationConstants.UNSUPPORTED_DOCUMENT_TYPE));
    }

    public DocumentReader resolve(DocumentFormat format) {
        DocumentReader reader = readers.get(format);
        if (reader == null) {
            throw new DocumentReadException(ApplicationConstants.UNSUPPORTED_DOCUMENT_TYPE);
        }
        return reader;
    }
}
