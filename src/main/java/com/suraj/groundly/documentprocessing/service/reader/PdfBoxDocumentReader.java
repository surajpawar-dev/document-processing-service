package com.suraj.groundly.documentprocessing.service.reader;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import com.suraj.groundly.documentprocessing.service.reader.ocr.OcrException;
import com.suraj.groundly.documentprocessing.service.reader.ocr.PdfPageOcr;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads a PDF page by page. A page with little or no text, such as a scanned page, is read with OCR
 * instead. If OCR fails once, the rest of the document is read without it, so a missing or broken
 * OCR program does not slow every page down.
 */
@Component
public class PdfBoxDocumentReader implements DocumentReader {

    private static final Logger log = LoggerFactory.getLogger(PdfBoxDocumentReader.class);
    private static final String PAGE_SEPARATOR = "\f";

    private final PdfPageOcr pageOcr;

    public PdfBoxDocumentReader(PdfPageOcr pageOcr) {
        this.pageOcr = pageOcr;
    }

    @Override
    public Set<DocumentFormat> formats() {
        return Set.of(DocumentFormat.PDF);
    }

    @Override
    public ReadDocument read(InputStream inputStream, DocumentReadContext context) {
        try (var document = Loader.loadPDF(inputStream.readAllBytes())) {
            if (log.isInfoEnabled()) {
                log.info(
                        "Extracting PDF text sourceBucket={} sourceKey={}",
                        context.sourceBucket(),
                        context.sourceKey());
            }
            var pages = new ArrayList<ReadPage>(document.getNumberOfPages());
            int ocrPages = readPages(document, context, pages);
            var text = String.join(PAGE_SEPARATOR, pages.stream().map(ReadPage::text).toList());
            return new ReadDocument(
                    text,
                    List.copyOf(pages),
                    Map.of(
                            ApplicationConstants.METADATA_PAGE_COUNT,
                            pages.size(),
                            ApplicationConstants.METADATA_FORMAT,
                            DocumentFormat.PDF.name(),
                            ApplicationConstants.METADATA_OCR_PAGES,
                            ocrPages));
        } catch (IOException ex) {
            throw new DocumentReadException("Unable to extract text from PDF", ex);
        }
    }

    /** Fills {@code pages} and returns how many were read with OCR. */
    private int readPages(PDDocument document, DocumentReadContext context, List<ReadPage> pages)
            throws IOException {
        var stripper = new PDFTextStripper();
        var renderer = new PDFRenderer(document);
        boolean ocrAvailable = true;
        int ocrPages = 0;
        for (int pageNumber = 1; pageNumber <= document.getNumberOfPages(); pageNumber++) {
            stripper.setStartPage(pageNumber);
            stripper.setEndPage(pageNumber);
            String text = stripper.getText(document);
            if (ocrAvailable && ocrPages < pageOcr.maxPages() && pageOcr.looksScanned(text)) {
                try {
                    text = pageOcr.read(renderer, pageNumber - 1);
                    ocrPages++;
                } catch (OcrException ex) {
                    ocrAvailable = false;
                    log.warn(
                            "OCR failed, reading the rest without it sourceKey={} page={}",
                            context.sourceKey(),
                            pageNumber,
                            ex);
                }
            }
            pages.add(new ReadPage(pageNumber, text, Map.of()));
        }
        return ocrPages;
    }
}
