package com.suraj.groundly.documentprocessing.service.reader.ocr;

import com.suraj.groundly.documentprocessing.properties.OcrProperties;
import java.io.IOException;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;

/** Decides which PDF pages look scanned and reads them with OCR. */
@Component
public class PdfPageOcr {

    private final OcrProperties properties;
    private final OcrEngine engine;

    public PdfPageOcr(OcrProperties properties, OcrEngine engine) {
        this.properties = properties;
        this.engine = engine;
    }

    /** Whether a page with this extracted text should be read with OCR. */
    public boolean looksScanned(String pageText) {
        return properties.isEnabled()
                && pageText.strip().length() < properties.getMinPageCharacters();
    }

    public int maxPages() {
        return properties.getMaxPages();
    }

    /**
     * Renders one page (counted from 0) in grey and reads its text.
     *
     * @throws OcrException when the page cannot be rendered or read
     */
    public String read(PDFRenderer renderer, int pageIndex) {
        try {
            var image = renderer.renderImageWithDPI(pageIndex, properties.getDpi(), ImageType.GRAY);
            return engine.recognise(image);
        } catch (IOException ex) {
            throw new OcrException("Unable to render page " + (pageIndex + 1), ex);
        }
    }
}
