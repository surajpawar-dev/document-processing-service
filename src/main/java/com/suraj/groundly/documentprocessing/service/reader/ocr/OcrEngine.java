package com.suraj.groundly.documentprocessing.service.reader.ocr;

import java.awt.image.BufferedImage;

/** Reads the text in an image. */
public interface OcrEngine {

    /**
     * Returns the text in the image.
     *
     * @throws OcrException when the image cannot be read
     */
    String recognise(BufferedImage image);
}
