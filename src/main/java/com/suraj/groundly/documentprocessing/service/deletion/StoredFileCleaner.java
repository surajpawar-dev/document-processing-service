package com.suraj.groundly.documentprocessing.service.deletion;

import com.suraj.groundly.documentprocessing.client.s3.S3DocumentClient;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Removes a deleted document's file from storage once the delete has committed. A failure here only
 * leaves an unused file behind, so it is logged and counted, not raised.
 */
@Component
public class StoredFileCleaner {

    static final String FAILURE_METRIC = "documents.file.delete.failed";

    private static final Logger log = LoggerFactory.getLogger(StoredFileCleaner.class);

    private final S3DocumentClient s3DocumentClient;
    private final Counter failures;

    public StoredFileCleaner(S3DocumentClient s3DocumentClient, MeterRegistry meterRegistry) {
        this.s3DocumentClient = s3DocumentClient;
        this.failures = meterRegistry.counter(FAILURE_METRIC);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void remove(StoredFileRemoval removal) {
        if (StringUtils.isAnyBlank(removal.bucket(), removal.key())) {
            return;
        }
        try {
            s3DocumentClient.deleteObject(removal.bucket(), removal.key());
        } catch (RuntimeException ex) {
            failures.increment();
            log.warn(
                    "Stored file was left behind for deleted document documentId={} key={}",
                    removal.documentId(),
                    removal.key(),
                    ex);
        }
    }
}
