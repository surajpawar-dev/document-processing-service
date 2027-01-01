package com.suraj.groundly.documentprocessing.validation;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.suraj.groundly.documentprocessing.dto.ProcessDocumentRequest;
import com.suraj.groundly.documentprocessing.exception.ValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DocumentRequestValidatorTest {

    private static final String VALID_CHECKSUM = "a".repeat(64);

    private final DocumentRequestValidator validator = new DocumentRequestValidator();

    @Test
    void acceptsValidPdfRequest() {
        var request =
                new ProcessDocumentRequest(
                        "contract.pdf",
                        "document-processing-prod",
                        "incoming/contract.pdf",
                        VALID_CHECKSUM,
                        "en");

        assertDoesNotThrow(() -> validator.validate(request));
    }

    @ParameterizedTest
    @ValueSource(strings = {"notes.docx", "notes.TXT", "readme.md", "page.html", "page.htm"})
    void acceptsEveryReadableFormat(String fileName) {
        var request =
                new ProcessDocumentRequest(
                        fileName,
                        "document-processing-prod",
                        "incoming/" + fileName,
                        VALID_CHECKSUM,
                        "en");

        assertDoesNotThrow(() -> validator.validate(request));
    }

    @Test
    void rejectsFilesThatCannotBeRead() {
        var request =
                new ProcessDocumentRequest(
                        "contract.exe",
                        "document-processing-prod",
                        "incoming/contract.exe",
                        VALID_CHECKSUM,
                        "en");

        assertThrows(ValidationException.class, () -> validator.validate(request));
    }

    @Test
    void rejectsInvalidChecksum() {
        var request =
                new ProcessDocumentRequest(
                        "contract.pdf",
                        "document-processing-prod",
                        "incoming/contract.pdf",
                        "not-a-sha256",
                        "en");

        assertThrows(ValidationException.class, () -> validator.validate(request));
    }

    @Test
    void rejectsUnsafeS3Key() {
        var request =
                new ProcessDocumentRequest(
                        "contract.pdf",
                        "document-processing-prod",
                        "../contract.pdf",
                        VALID_CHECKSUM,
                        "en");

        assertThrows(ValidationException.class, () -> validator.validate(request));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bad_Bucket", "my..bucket", "192.168.10.1", "ab", "-start"})
    void rejectsInvalidBuckets(String bucket) {
        var request =
                new ProcessDocumentRequest(
                        "a.pdf", bucket, "documents/a.pdf", "a".repeat(64), "en");

        assertThatThrownBy(() -> validator.validate(request))
                .isInstanceOf(ValidationException.class)
                .hasMessage("S3 bucket name is invalid");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/root.pdf", "a/../b.pdf", " "})
    void rejectsInvalidKeys(String key) {
        var request = new ProcessDocumentRequest("a.pdf", "documents", key, "a".repeat(64), "en");

        assertThatThrownBy(() -> validator.validate(request))
                .isInstanceOf(ValidationException.class)
                .hasMessage("S3 object key is invalid");
    }

    @Test
    void rejectsAMissingRequest() {
        assertThatThrownBy(() -> validator.validate(null)).isInstanceOf(ValidationException.class);
    }
}
