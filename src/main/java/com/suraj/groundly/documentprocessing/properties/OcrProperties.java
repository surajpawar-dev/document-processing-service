package com.suraj.groundly.documentprocessing.properties;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Settings for reading scanned PDF pages with Tesseract OCR. */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "app.ocr")
public class OcrProperties {

    /** Whether pages with little or no text are read with OCR. */
    private boolean enabled = true;

    /** The Tesseract program to run. */
    @NotBlank private String command = "tesseract";

    /** Tesseract language codes, such as {@code eng} or {@code eng+hin}. */
    @NotBlank private String language = "eng";

    /** Resolution pages are rendered at before OCR. */
    @Min(72) @Max(600) private int dpi = 300;

    /** A page with fewer characters of text than this is treated as scanned. */
    @Min(0) private int minPageCharacters = 20;

    /** Most pages of one document that are read with OCR. */
    @Min(1) private int maxPages = 100;

    /** Time limit for reading one page. */
    @NotNull private Duration pageTimeout = Duration.ofMinutes(1);
}
