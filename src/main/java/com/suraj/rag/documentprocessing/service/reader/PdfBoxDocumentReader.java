package com.suraj.rag.documentprocessing.service.reader;

import com.suraj.rag.documentprocessing.constants.ApplicationConstants;
import com.suraj.rag.documentprocessing.enums.DocumentFormat;
import com.suraj.rag.documentprocessing.exception.DocumentReadException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class PdfBoxDocumentReader implements DocumentReader {

    private static final Logger log = LoggerFactory.getLogger(PdfBoxDocumentReader.class);

    @Override
    public Set<DocumentFormat> formats() {
        return Set.of(DocumentFormat.PDF);
    }

    @Override
    public ReadDocument read(InputStream inputStream, DocumentReadContext context) {
        try (var document = Loader.loadPDF(inputStream.readAllBytes())) {
            String sourceBucket = context.sourceBucket();
            String sourceKey = context.sourceKey();
            log.info("Extracting PDF text sourceBucket={} sourceKey={}", sourceBucket, sourceKey);
            var stripper = new PDFTextStripper();
            var text = stripper.getText(document);
            return new ReadDocument(
                    text,
                    List.of(),
                    Map.of(
                            ApplicationConstants.METADATA_PAGE_COUNT,
                            document.getNumberOfPages(),
                            ApplicationConstants.METADATA_FORMAT,
                            DocumentFormat.PDF.name()));
        } catch (Exception ex) {
            throw new DocumentReadException("Unable to extract text from PDF", ex);
        }
    }
}
