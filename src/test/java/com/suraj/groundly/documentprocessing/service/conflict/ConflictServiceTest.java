package com.suraj.groundly.documentprocessing.service.conflict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.entity.DocumentChunk;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.ChunkRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

class ConflictServiceTest {

    private DocumentRepository documents;
    private ChunkRepository chunks;
    private DocumentAccess access;
    private Caller caller;
    private ConflictService service;

    @BeforeEach
    void setUp() {
        documents = mock(DocumentRepository.class);
        chunks = mock(ChunkRepository.class);
        access = mock(DocumentAccess.class);
        caller = mock(Caller.class);
        service = new ConflictService(documents, chunks, access, caller, new ConflictFinder());
    }

    private Document document(
            String name,
            String title,
            Instant uploaded,
            DocumentProcessingStatus status,
            String text) {
        Document document = new Document();
        UUID id = UUID.randomUUID();
        ReflectionTestUtils.setField(document, "id", id);
        ReflectionTestUtils.setField(document, "createdAt", uploaded);
        document.setFileName(name);
        document.setProcessingStatus(status);
        if (title != null) {
            document.setMetadata(Map.of("title", title));
        }
        DocumentChunk chunk = new DocumentChunk();
        ReflectionTestUtils.setField(chunk, "id", UUID.randomUUID());
        chunk.setChunkOrder(0);
        chunk.setContent(text);
        when(chunks.findByDocumentIdOrderByChunkOrderAsc(eq(id), any(Pageable.class)))
                .thenReturn(List.of(chunk));
        return document;
    }

    @Test
    void withNoDocumentsNamedTheCallersNewestReadyDocumentsAreCompared() {
        Document old =
                document(
                        "handbook.pdf",
                        "Staff handbook",
                        Instant.parse("2026-01-01T00:00:00Z"),
                        DocumentProcessingStatus.INDEXED,
                        "Claims close after 30 days of the purchase.");
        Document recent =
                document(
                        "expenses.html",
                        null,
                        Instant.parse("2026-06-01T00:00:00Z"),
                        DocumentProcessingStatus.INDEXED,
                        "Claims close after 45 days of the purchase.");
        Document busy =
                document(
                        "draft.pdf",
                        null,
                        Instant.parse("2026-07-01T00:00:00Z"),
                        DocumentProcessingStatus.CHUNKING,
                        "Claims close after 60 days of the purchase.");
        when(caller.ownerScope()).thenReturn(Optional.of("asha"));
        when(documents.findLatestByOwnerId(eq("asha"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(busy, recent, old)));

        ConflictReport report = service.find(new ConflictRequest(null));

        assertThat(report.documentsChecked()).isEqualTo(2);
        assertThat(report.limited()).isFalse();
        assertThat(report.conflicts()).hasSize(1);
        Conflict conflict = report.conflicts().get(0);
        assertThat(conflict.older().title()).isEqualTo("Staff handbook");
        assertThat(conflict.newer().fileName()).isEqualTo("expenses.html");
        assertThat(conflict.reason()).isEqualTo("One says 30, the other says 45.");
    }

    @Test
    void namedDocumentsAreComparedOnlyWhenTheCallerMayReadThem() {
        Document mine =
                document(
                        "mine.html",
                        null,
                        Instant.parse("2026-01-01T00:00:00Z"),
                        DocumentProcessingStatus.INDEXED,
                        "Claims close after 30 days of the purchase.");
        UUID notMine = UUID.randomUUID();
        when(access.readable(List.of(mine.getId(), notMine))).thenReturn(List.of(mine.getId()));
        when(documents.findAllById(List.of(mine.getId()))).thenReturn(List.of(mine));

        ConflictReport report = service.find(new ConflictRequest(List.of(mine.getId(), notMine)));

        assertThat(report.documentsChecked()).isEqualTo(1);
        assertThat(report.conflicts()).isEmpty();
    }
}
