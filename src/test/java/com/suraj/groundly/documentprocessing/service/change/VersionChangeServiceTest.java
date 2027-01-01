package com.suraj.groundly.documentprocessing.service.change;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.entity.DocumentChunk;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.ChunkRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

class VersionChangeServiceTest {

    private static final UUID GROUP = UUID.randomUUID();

    private DocumentRepository documents;
    private ChunkRepository chunks;
    private DocumentAccess access;
    private Caller caller;
    private VersionChangeService service;

    @BeforeEach
    void setUp() {
        documents = mock(DocumentRepository.class);
        chunks = mock(ChunkRepository.class);
        access = mock(DocumentAccess.class);
        caller = mock(Caller.class);
        service =
                new VersionChangeService(
                        documents, chunks, access, caller, new VersionChangeFinder());
        when(access.canRead(any())).thenReturn(true);
        when(caller.canSee(any())).thenReturn(true);
    }

    private Document version(int number, DocumentProcessingStatus status, String text) {
        Document document = new Document();
        UUID id = UUID.randomUUID();
        ReflectionTestUtils.setField(document, "id", id);
        ReflectionTestUtils.setField(
                document, "createdAt", Instant.parse("2026-0" + number + "-01T00:00:00Z"));
        document.setFileName("policy.pdf");
        document.setOwnerId("asha");
        document.setVersionGroupId(GROUP);
        document.setVersionNumber(number);
        document.setProcessingStatus(status);
        DocumentChunk chunk = new DocumentChunk();
        ReflectionTestUtils.setField(chunk, "id", UUID.randomUUID());
        chunk.setChunkOrder(0);
        chunk.setContent(text);
        when(chunks.findByDocumentIdOrderByChunkOrderAsc(eq(id), any(Pageable.class)))
                .thenReturn(List.of(chunk));
        when(documents.findById(id)).thenReturn(Optional.of(document));
        return document;
    }

    @Test
    void comparesWithTheVersionJustBefore() {
        Document first =
                version(1, DocumentProcessingStatus.INDEXED, "Claims close after 30 days.");
        Document second =
                version(2, DocumentProcessingStatus.INDEXED, "Claims close after 45 days.");
        Document third =
                version(3, DocumentProcessingStatus.INDEXED, "Claims close after 60 days.");
        when(documents.findByVersionGroupIdOrderByVersionNumberDesc(GROUP))
                .thenReturn(List.of(third, second, first));

        VersionChanges changes = service.changes(third.getId());

        assertThat(changes.previousDocumentId()).isEqualTo(second.getId());
        assertThat(changes.previousVersionNumber()).isEqualTo(2);
        assertThat(changes.ready()).isTrue();
        assertThat(changes.summary()).isEqualTo("1 sentence changed.");
        assertThat(changes.changes().get(0).reason()).isEqualTo("Was 45, now 60.");
    }

    @Test
    void aVersionStillBeingReadIsNotComparedYet() {
        Document first =
                version(1, DocumentProcessingStatus.INDEXED, "Claims close after 30 days.");
        Document second = version(2, DocumentProcessingStatus.CHUNKING, "");
        when(documents.findByVersionGroupIdOrderByVersionNumberDesc(GROUP))
                .thenReturn(List.of(second, first));

        VersionChanges changes = service.changes(second.getId());

        assertThat(changes.ready()).isFalse();
        assertThat(changes.summary()).startsWith("Version 2 is still being read");
        assertThat(changes.changes()).isEmpty();
    }

    @Test
    void aFirstVersionHasNothingToCompare() {
        Document only = version(1, DocumentProcessingStatus.INDEXED, "Claims close after 30 days.");
        only.setVersionGroupId(null);

        VersionChanges changes = service.changes(only.getId());

        assertThat(changes.previousDocumentId()).isNull();
        assertThat(changes.summary()).isEqualTo(VersionChangeService.FIRST_VERSION);
    }

    @Test
    void someoneWhoCannotReadTheDocumentGetsNotFound() {
        Document first =
                version(1, DocumentProcessingStatus.INDEXED, "Claims close after 30 days.");
        when(access.canRead(first)).thenReturn(false);

        assertThatThrownBy(() -> service.changes(first.getId()))
                .isInstanceOf(DocumentNotFoundException.class);
    }

    @Test
    void theSummaryNamesEachKindOfChange() {
        assertThat(VersionChangeService.summary(2, 1, 1))
                .isEqualTo("2 sentences changed, 1 added and 1 removed.");
        assertThat(VersionChangeService.summary(0, 3, 0)).isEqualTo("3 sentences added.");
        assertThat(VersionChangeService.summary(0, 1, 2))
                .isEqualTo("1 sentence added and 2 removed.");
        assertThat(VersionChangeService.summary(0, 0, 0))
                .isEqualTo(VersionChangeService.NO_CHANGES);
    }
}
