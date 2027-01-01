package com.suraj.groundly.documentprocessing.service.reader.ocr;

/** OCR could not read a page. */
public class OcrException extends RuntimeException {

    public OcrException(String message) {
        super(message);
    }

    public OcrException(String message, Throwable cause) {
        super(message, cause);
    }
}
