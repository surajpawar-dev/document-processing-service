package com.suraj.groundly.documentprocessing.service.file;

import java.io.InputStream;
import org.springframework.http.MediaType;

/**
 * An uploaded file, ready to send to the browser.
 *
 * @param disposition {@code inline} for a type that browsers show safely, {@code attachment}
 *     otherwise
 */
public record DocumentFile(
        String fileName, MediaType mediaType, String disposition, InputStream content) {}
