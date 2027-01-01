package com.suraj.groundly.documentprocessing.validation;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.dto.ProcessDocumentRequest;
import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.exception.ValidationException;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

@Component
/** Checks a processing request before any work starts. */
public class DocumentRequestValidator {

    private static final Pattern SHA_256_PATTERN = Pattern.compile("^[a-fA-F0-9]{64}$");
    private static final Pattern S3_BUCKET_PATTERN =
            Pattern.compile("^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$");
    private static final Pattern IP_ADDRESS_PATTERN =
            Pattern.compile("^\\d+\\.\\d+\\.\\d+\\.\\d+$");
    private static final String PARENT_PATH = "..";
    private static final String ROOT_PATH = "/";

    public void validate(ProcessDocumentRequest request) {
        if (request == null) {
            throw new ValidationException("Document processing request is required");
        }
        if (DocumentFormat.fromFileName(request.fileName()).isEmpty()) {
            throw new ValidationException(ApplicationConstants.UNSUPPORTED_DOCUMENT_TYPE);
        }
        if (!SHA_256_PATTERN.matcher(StringUtils.defaultString(request.checksum())).matches()) {
            throw new ValidationException("Checksum must be a SHA-256 hex digest");
        }
        if (!S3_BUCKET_PATTERN.matcher(StringUtils.defaultString(request.s3Bucket())).matches()
                || request.s3Bucket().contains(PARENT_PATH)
                || IP_ADDRESS_PATTERN.matcher(request.s3Bucket()).matches()) {
            throw new ValidationException("S3 bucket name is invalid");
        }
        if (StringUtils.isBlank(request.s3Key())
                || request.s3Key().startsWith(ROOT_PATH)
                || request.s3Key().contains(PARENT_PATH)) {
            throw new ValidationException("S3 object key is invalid");
        }
    }
}
