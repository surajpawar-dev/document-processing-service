package com.suraj.groundly.documentprocessing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.client.s3.S3DocumentClient;
import com.suraj.groundly.documentprocessing.dto.ProcessDocumentRequest;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.enums.ChunkingStrategyType;
import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import com.suraj.groundly.documentprocessing.properties.ChunkingProperties;
import com.suraj.groundly.documentprocessing.service.chunker.ChunkPageLocator;
import com.suraj.groundly.documentprocessing.service.chunker.ChunkingStrategy;
import com.suraj.groundly.documentprocessing.service.chunker.ChunkingStrategyResolver;
import com.suraj.groundly.documentprocessing.service.chunker.TextChunk;
import com.suraj.groundly.documentprocessing.service.cleaner.CleanedDocument;
import com.suraj.groundly.documentprocessing.service.cleaner.TextCleaner;
import com.suraj.groundly.documentprocessing.service.reader.DocumentReader;
import com.suraj.groundly.documentprocessing.service.reader.DocumentReaderResolver;
import com.suraj.groundly.documentprocessing.service.reader.ReadDocument;
import com.suraj.groundly.documentprocessing.service.storage.DocumentStorageService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class DocumentProcessingWorkerTest {

    private static final UUID ID = UUID.randomUUID();
    private static final ProcessDocumentRequest REQUEST =
            new ProcessDocumentRequest("a.pdf", "bucket", "key", "sum", "en", ID, "user-1");

    private final S3DocumentClient s3 = mock(S3DocumentClient.class);
    private final DocumentReader reader = mock(DocumentReader.class);
    private final TextCleaner cleaner = mock(TextCleaner.class);
    private final ChunkingStrategy strategy = mock(ChunkingStrategy.class);
    private final DocumentStorageService storage = mock(DocumentStorageService.class);
    private final DocumentReadyCompletion completion = mock(DocumentReadyCompletion.class);
    private DocumentProcessingWorker worker;

    @BeforeEach
    void setUp() {
        when(reader.formats()).thenReturn(Set.of(DocumentFormat.PDF));
        when(strategy.type()).thenReturn(ChunkingStrategyType.RECURSIVE);
        ChunkingProperties chunking = new ChunkingProperties();
        chunking.setStrategy(ChunkingStrategyType.RECURSIVE);
        worker =
                new DocumentProcessingWorker(
                        s3,
                        new DocumentReaderResolver(List.of(reader)),
                        cleaner,
                        new ChunkingStrategyResolver(List.of(strategy)),
                        chunking,
                        new ChunkPageLocator(),
                        storage,
                        completion);
    }

    @Test
    void readsCleansSplitsStoresAndMarksReadyInThatOrder() {
        Document document = new Document();
        document.setId(ID);
        document.setChunkCount(1);
        ReadDocument read = new ReadDocument("text", List.of(), Map.of("pageCount", 2));
        CleanedDocument cleaned = new CleanedDocument("text", Map.of());
        List<TextChunk> chunks =
                List.of(new TextChunk(0, "text", 1, null, null, "en", "s3", null, Map.of()));
        when(s3.readObject("bucket", "key")).thenReturn(new ByteArrayInputStream(new byte[0]));
        when(reader.read(any(), any())).thenReturn(read);
        when(cleaner.clean(read)).thenReturn(cleaned);
        when(strategy.chunk(cleaned)).thenReturn(chunks);
        when(storage.getDocument(ID)).thenReturn(document);
        when(completion.markReady(ID)).thenReturn(document);

        worker.processAsync(ID, REQUEST);

        InOrder order = inOrder(storage, completion);
        order.verify(storage)
                .updateStatus(eq(ID), eq(DocumentProcessingStatus.READING), anyString());
        order.verify(storage).updateReadMetadata(ID, 2, read.metadata());
        order.verify(storage)
                .updateStatus(eq(ID), eq(DocumentProcessingStatus.CLEANING), anyString());
        order.verify(storage)
                .updateStatus(eq(ID), eq(DocumentProcessingStatus.CHUNKING), anyString());
        order.verify(storage)
                .updateStatus(eq(ID), eq(DocumentProcessingStatus.STORING), anyString());
        order.verify(storage).replaceChunks(document, chunks);
        order.verify(completion).markReady(ID);
        verify(storage, never()).updateStatus(eq(ID), eq(DocumentProcessingStatus.FAILED), any());
    }

    @Test
    void aFailureMarksTheDocumentFailedWithItsReason() {
        when(s3.readObject("bucket", "key"))
                .thenThrow(new DocumentReadException("Unable to read document from S3", null));

        worker.processAsync(ID, REQUEST);

        verify(storage)
                .updateStatus(
                        ID, DocumentProcessingStatus.FAILED, "Unable to read document from S3");
        verify(completion, never()).markReady(any());
    }

    @Test
    void aFailureWithoutAMessageUsesTheDefaultReason() {
        when(s3.readObject("bucket", "key")).thenThrow(new IllegalStateException());

        worker.processAsync(ID, REQUEST);

        verify(storage)
                .updateStatus(ID, DocumentProcessingStatus.FAILED, "Document processing failed");
    }

    @Test
    void aStreamThatCannotBeClosedIsAReadError() {
        InputStream broken =
                new ByteArrayInputStream(new byte[0]) {
                    @Override
                    public void close() throws IOException {
                        throw new IOException("closed");
                    }
                };
        when(s3.readObject("bucket", "key")).thenReturn(broken);
        when(reader.read(any(), any())).thenReturn(new ReadDocument("t", List.of(), Map.of()));

        assertThatThrownBy(() -> worker.process(ID, REQUEST))
                .isInstanceOf(DocumentReadException.class);
        assertThat(REQUEST.documentId()).isEqualTo(ID);
    }

    @Test
    void aFileOfAnUnknownTypeFailsWithoutBeingRead() {
        var request = new ProcessDocumentRequest("tool.exe", "bucket", "key", "sum", "en", ID, "u");

        worker.processAsync(ID, request);

        verify(storage)
                .updateStatus(
                        eq(ID), eq(DocumentProcessingStatus.FAILED), contains("Only PDF, Word"));
        verify(s3, never()).readObject(anyString(), anyString());
    }
}
