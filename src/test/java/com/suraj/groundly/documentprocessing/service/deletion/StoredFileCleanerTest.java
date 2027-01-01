package com.suraj.groundly.documentprocessing.service.deletion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.suraj.groundly.documentprocessing.client.s3.S3DocumentClient;
import com.suraj.groundly.documentprocessing.exception.StorageException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StoredFileCleanerTest {

    private final S3DocumentClient s3 = mock(S3DocumentClient.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final StoredFileCleaner cleaner = new StoredFileCleaner(s3, meters);

    @Test
    void theStoredFileIsRemoved() {
        cleaner.remove(new StoredFileRemoval(UUID.randomUUID(), "docs", "a.pdf"));

        verify(s3).deleteObject("docs", "a.pdf");
    }

    @Test
    void aFailureIsCountedAndNotRaised() {
        doThrow(new StorageException("down", new IllegalStateException()))
                .when(s3)
                .deleteObject(anyString(), anyString());

        cleaner.remove(new StoredFileRemoval(UUID.randomUUID(), "docs", "a.pdf"));

        assertThat(meters.counter(StoredFileCleaner.FAILURE_METRIC).count()).isEqualTo(1.0);
    }

    @Test
    void aDocumentWithNoStoredFileIsSkipped() {
        cleaner.remove(new StoredFileRemoval(UUID.randomUUID(), "docs", " "));

        verify(s3, never()).deleteObject(anyString(), anyString());
    }
}
