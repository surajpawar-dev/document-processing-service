package com.suraj.groundly.documentprocessing.properties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "app.aws")
public class AwsProperties {

    @NotBlank private String region;

    @Valid private S3 s3 = new S3();

    @Valid private Sqs sqs = new Sqs();

    @Getter
    @Setter
    public static class S3 {
        @NotBlank private String bucket;

        private String endpoint;

        private boolean pathStyleAccessEnabled;
    }

    @Getter
    @Setter
    public static class Sqs {
        private String endpoint;

        private String documentReadyQueueUrl;

        /** Queue the embedding service reads to remove a deleted document's vectors. */
        private String documentDeletedQueueUrl;

        /** Queue the upload service publishes to when a file has been stored. */
        private String documentUploadedQueueUrl;

        /** Queue the embedding service publishes to when a document's vectors are stored. */
        private String embeddingCreatedQueueUrl;

        /** Turns the SQS pollers on. Off by default so the service can run without SQS. */
        private boolean listenerEnabled;

        @Min(1) @Max(10) private int maxMessages = 5;

        @Min(0) @Max(20) private int waitTimeSeconds = 10;

        @Min(1) private int visibilityTimeoutSeconds = 120;
    }
}
