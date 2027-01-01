package com.suraj.groundly.documentprocessing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.dto.DocumentReadyEvent;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.service.event.DocumentEventPublisher;
import com.suraj.groundly.documentprocessing.service.storage.DocumentStorageService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentReadyCompletionTest {

    @Test
    void marksTheDocumentReadyAndAnnouncesIt() {
        DocumentStorageService storage = mock(DocumentStorageService.class);
        DocumentEventPublisher publisher = mock(DocumentEventPublisher.class);
        Instant now = Instant.parse("2026-12-31T09:00:00Z");
        UUID id = UUID.randomUUID();
        Document document = new Document();
        document.setId(id);
        document.setChecksum("sum");
        document.setChunkCount(7);
        when(storage.updateStatus(eq(id), eq(DocumentProcessingStatus.READY), anyString()))
                .thenReturn(document);

        Document ready =
                new DocumentReadyCompletion(storage, publisher, Clock.fixed(now, ZoneOffset.UTC))
                        .markReady(id);

        assertThat(ready).isSameAs(document);
        verify(publisher).publishDocumentReady(new DocumentReadyEvent(id, "sum", 7, now));
    }
}
