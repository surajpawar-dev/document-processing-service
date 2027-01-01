package com.suraj.groundly.documentprocessing.service;

import com.suraj.groundly.documentprocessing.client.s3.S3DocumentClient;
import com.suraj.groundly.documentprocessing.config.AsyncProcessingConfig;
import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.dto.ProcessDocumentRequest;
import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import com.suraj.groundly.documentprocessing.properties.ChunkingProperties;
import com.suraj.groundly.documentprocessing.service.chunker.ChunkPageLocator;
import com.suraj.groundly.documentprocessing.service.chunker.ChunkingStrategyResolver;
import com.suraj.groundly.documentprocessing.service.cleaner.TextCleaner;
import com.suraj.groundly.documentprocessing.service.reader.DocumentReadContext;
import com.suraj.groundly.documentprocessing.service.reader.DocumentReaderResolver;
import com.suraj.groundly.documentprocessing.service.reader.ReadDocument;
import com.suraj.groundly.documentprocessing.service.storage.DocumentStorageService;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DocumentProcessingWorker {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessingWorker.class);

    private final S3DocumentClient s3DocumentClient;
    private final DocumentReaderResolver documentReaderResolver;
    private final TextCleaner textCleaner;
    private final ChunkingStrategyResolver chunkingStrategyResolver;
    private final ChunkingProperties chunkingProperties;
    private final ChunkPageLocator chunkPageLocator;
    private final DocumentStorageService storageService;
    private final DocumentReadyCompletion readyCompletion;

    @Async(AsyncProcessingConfig.DOCUMENT_PROCESSING_EXECUTOR)
    public void processAsync(UUID documentId, ProcessDocumentRequest request) {
        try {
            process(documentId, request);
        } catch (RuntimeException ex) {
            log.error("Document processing failed documentId={}", documentId, ex);
            storageService.updateStatus(
                    documentId, DocumentProcessingStatus.FAILED, failureMessage(ex));
        }
    }

    void process(UUID documentId, ProcessDocumentRequest request) {
        String sourceBucket = request.s3Bucket();
        String sourceKey = request.s3Key();
        log.info(
                "Document processing started documentId={} sourceBucket={} sourceKey={}",
                documentId,
                sourceBucket,
                sourceKey);

        storageService.updateStatus(
                documentId, DocumentProcessingStatus.READING, ApplicationConstants.STATUS_READING);
        var format = documentReaderResolver.formatOf(request.fileName());
        var readContext =
                new DocumentReadContext(
                        request.fileName(),
                        format.contentType(),
                        request.s3Bucket(),
                        request.s3Key(),
                        request.checksum(),
                        request.language());
        var readDocument = readDocument(request, readContext, format);
        storageService.updateReadMetadata(
                documentId, pageCount(readDocument.metadata()), readDocument.metadata());

        storageService.updateStatus(
                documentId,
                DocumentProcessingStatus.CLEANING,
                ApplicationConstants.STATUS_CLEANING);
        var cleanedDocument = textCleaner.clean(readDocument);

        storageService.updateStatus(
                documentId,
                DocumentProcessingStatus.CHUNKING,
                ApplicationConstants.STATUS_CHUNKING);
        var chunks =
                chunkPageLocator.withPages(
                        cleanedDocument,
                        chunkingStrategyResolver
                                .resolve(chunkingProperties.getStrategy())
                                .chunk(cleanedDocument));

        storageService.updateStatus(
                documentId, DocumentProcessingStatus.STORING, ApplicationConstants.STATUS_STORING);
        var document = storageService.getDocument(documentId);
        storageService.replaceChunks(document, chunks);

        var ready = readyCompletion.markReady(documentId);
        log.info(
                "Document processing completed documentId={} chunkCount={}",
                ready.getId(),
                ready.getChunkCount());
    }

    private ReadDocument readDocument(
            ProcessDocumentRequest request,
            DocumentReadContext readContext,
            DocumentFormat format) {
        var reader = documentReaderResolver.resolve(format);
        try (var inputStream = s3DocumentClient.readObject(request.s3Bucket(), request.s3Key())) {
            return reader.read(inputStream, readContext);
        } catch (IOException ex) {
            throw new DocumentReadException("Unable to close source document stream", ex);
        }
    }

    private Integer pageCount(Map<String, Object> metadata) {
        var value = metadata.get(ApplicationConstants.METADATA_PAGE_COUNT);
        return value instanceof Number number ? number.intValue() : null;
    }

    private String failureMessage(RuntimeException ex) {
        return ex.getMessage() == null || ex.getMessage().isBlank()
                ? ApplicationConstants.STATUS_FAILED
                : ex.getMessage();
    }
}
