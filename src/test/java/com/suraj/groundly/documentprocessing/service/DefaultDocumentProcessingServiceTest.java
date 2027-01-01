package com.suraj.groundly.documentprocessing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.dto.ProcessDocumentRequest;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.entity.DocumentChunk;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.mapper.DocumentMapper;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.ChunkRepository;
import com.suraj.groundly.documentprocessing.repository.CollectionRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import com.suraj.groundly.documentprocessing.service.storage.DocumentStorageService;
import com.suraj.groundly.documentprocessing.service.version.DocumentVersionService;
import com.suraj.groundly.documentprocessing.validation.DocumentRequestValidator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class DefaultDocumentProcessingServiceTest {

    private static final String CHECKSUM = "a".repeat(64);
    private static final String OWNER = "user-1";

    private final DocumentStorageService storageService = mock(DocumentStorageService.class);
    private final DocumentProcessingWorker worker = mock(DocumentProcessingWorker.class);
    private final DocumentRepository documentRepository = mock(DocumentRepository.class);
    private final ChunkRepository chunkRepository = mock(ChunkRepository.class);
    private final DocumentVersionService versions = mock(DocumentVersionService.class);
    private final DefaultDocumentProcessingService service =
            new DefaultDocumentProcessingService(
                    storageService,
                    chunkRepository,
                    documentRepository,
                    new DocumentMapper(),
                    new DocumentRequestValidator(),
                    worker,
                    new Caller(),
                    new DocumentAccess(
                            new Caller(), mock(CollectionRepository.class), documentRepository),
                    versions);

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createsDocumentWithTheIdFromTheUploadService() {
        var documentId = UUID.randomUUID();
        var request = request(documentId);
        when(storageService.findDocument(documentId)).thenReturn(Optional.empty());
        when(storageService.createDocument(request))
                .thenReturn(document(documentId, DocumentProcessingStatus.RECEIVED));

        var response = service.process(request);

        assertThat(response.id()).isEqualTo(documentId);
        verify(worker).processAsync(documentId, request);
    }

    @Test
    void ignoresDuplicateRequestForDocumentAlreadyAccepted() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.READY)));

        var response = service.process(request(documentId));

        assertThat(response.processingStatus()).isEqualTo(DocumentProcessingStatus.READY);
        verify(storageService, never()).createDocument(any());
        verify(worker, never()).processAsync(any(), any());
    }

    @Test
    void retriesDocumentThatFailedBefore() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.FAILED)));
        when(storageService.resetForProcessing(documentId))
                .thenReturn(document(documentId, DocumentProcessingStatus.RECEIVED));

        service.process(request(documentId));

        verify(worker).processAsync(eq(documentId), any());
    }

    @Test
    void marksReadyDocumentIndexed() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.READY)));

        service.markIndexed(documentId);

        verify(storageService)
                .updateStatus(eq(documentId), eq(DocumentProcessingStatus.INDEXED), any());
        verify(versions).supersedeOlder(documentId);
    }

    @Test
    void anEarlierVersionCannotBeProcessedAgain() {
        var documentId = UUID.randomUUID();
        var document = document(documentId, DocumentProcessingStatus.INDEXED);
        document.setSupersededAt(java.time.Instant.EPOCH);
        when(storageService.getDocument(documentId)).thenReturn(document);

        assertThatThrownBy(() -> service.reprocess(documentId))
                .isInstanceOf(
                        com.suraj.groundly.documentprocessing.exception.ValidationException.class);
        verify(worker, never()).processAsync(any(), any());
    }

    @Test
    void doesNotMarkDocumentIndexedWhileItIsBeingReprocessed() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.CHUNKING)));

        service.markIndexed(documentId);

        verify(storageService, never()).updateStatus(any(), any(), any());
    }

    @Test
    void marksReadyDocumentFailedWhenEmbeddingGivesUp() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.READY)));

        service.markEmbeddingFailed(documentId, "Ollama unreachable");

        verify(storageService)
                .updateStatus(
                        documentId,
                        DocumentProcessingStatus.FAILED,
                        "Embedding failed: Ollama unreachable");
    }

    @Test
    void ignoresEmbeddingFailureForDocumentThatIsNotReady() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.INDEXED)));

        service.markEmbeddingFailed(documentId, "late failure");

        verify(storageService, never()).updateStatus(any(), any(), any());
    }

    private ProcessDocumentRequest request(UUID documentId) {
        return new ProcessDocumentRequest(
                "contract.pdf",
                "documents",
                "uploads/contract.pdf",
                CHECKSUM,
                "en",
                documentId,
                OWNER);
    }

    private Document document(UUID id, DocumentProcessingStatus status) {
        var document = new Document();
        document.setId(id);
        document.setFileName("contract.pdf");
        document.setSourceBucket("documents");
        document.setSourceKey("uploads/contract.pdf");
        document.setChecksum(CHECKSUM);
        document.setProcessingStatus(status);
        return document;
    }

    @Test
    void aSignedInPersonAlwaysOwnsWhatTheySubmit() {
        signIn("user-2", "USER");
        var documentId = UUID.randomUUID();
        var claimed = request(documentId);
        var owned = claimed.withOwner("user-2");
        when(storageService.findDocument(documentId)).thenReturn(Optional.empty());
        when(storageService.createDocument(owned))
                .thenReturn(document(documentId, DocumentProcessingStatus.RECEIVED));

        service.process(claimed);

        verify(storageService).createDocument(owned);
    }

    @Test
    void anotherServiceNamesTheOwner() {
        signIn("groundly-upload-service", Caller.ROLE_SERVICE);
        var documentId = UUID.randomUUID();
        var request = request(documentId);
        when(storageService.findDocument(documentId)).thenReturn(Optional.empty());
        when(storageService.createDocument(request))
                .thenReturn(document(documentId, DocumentProcessingStatus.RECEIVED));

        service.process(request);

        verify(storageService).createDocument(request);
    }

    @Test
    void someoneElsesDocumentIsNotFound() {
        signIn("user-2", "USER");
        var documentId = UUID.randomUUID();
        var document = document(documentId, DocumentProcessingStatus.READY);
        document.setOwnerId(OWNER);
        when(storageService.getDocument(documentId)).thenReturn(document);
        when(storageService.findDocument(documentId)).thenReturn(Optional.of(document));
        var request = request(documentId);

        assertThatThrownBy(() -> service.getDocument(documentId))
                .isInstanceOf(DocumentNotFoundException.class);
        assertThatThrownBy(() -> service.getStatus(documentId))
                .isInstanceOf(DocumentNotFoundException.class);
        assertThatThrownBy(() -> service.reprocess(documentId))
                .isInstanceOf(DocumentNotFoundException.class);
        assertThatThrownBy(() -> service.process(request))
                .isInstanceOf(DocumentNotFoundException.class);
        verify(storageService, never()).resetForProcessing(any());
    }

    @Test
    void theOwnerSeesTheirDocument() {
        signIn(OWNER, "USER");
        var documentId = UUID.randomUUID();
        var document = document(documentId, DocumentProcessingStatus.READY);
        document.setOwnerId(OWNER);
        when(storageService.getDocument(documentId)).thenReturn(document);

        assertThat(service.getDocument(documentId).ownerId()).isEqualTo(OWNER);
    }

    private static void signIn(String subject, String role) {
        Jwt jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "RS256")
                        .subject(subject)
                        .claim(Caller.ROLES_CLAIM, List.of(role))
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @Test
    void aPersonListsOnlyTheirOwnDocuments() {
        signIn(OWNER, "USER");
        var page = PageRequest.of(0, 20);
        var documentId = UUID.randomUUID();
        when(documentRepository.findLatestByOwnerId(OWNER, page))
                .thenReturn(
                        new PageImpl<>(
                                List.of(document(documentId, DocumentProcessingStatus.INDEXED)),
                                page,
                                1));

        var listed = service.listDocuments(page);

        assertThat(listed.content()).extracting("id").containsExactly(documentId);
        verify(documentRepository, never()).findLatest(page);
    }

    @Test
    void withoutLoginEveryDocumentIsListed() {
        var page = PageRequest.of(0, 20);
        when(documentRepository.findLatest(page)).thenReturn(new PageImpl<>(List.of(), page, 0));

        assertThat(service.listDocuments(page).totalElements()).isZero();
        verify(documentRepository, never()).findLatestByOwnerId(any(), any());
    }

    @Test
    void theChunksOfOneCitedPageAreReturned() {
        signIn(OWNER, "USER");
        var documentId = UUID.randomUUID();
        var document = document(documentId, DocumentProcessingStatus.INDEXED);
        document.setOwnerId(OWNER);
        when(storageService.getDocument(documentId)).thenReturn(document);
        var page = PageRequest.of(0, 50);
        var chunk = new DocumentChunk();
        chunk.setId(UUID.randomUUID());
        chunk.setDocument(document);
        chunk.setChecksum("c");
        chunk.setChunkOrder(4);
        chunk.setPageNumber(2);
        chunk.setContent("Remote work needs a manager's approval.");
        when(chunkRepository.findByDocumentIdAndPageNumber(documentId, 2, page))
                .thenReturn(new PageImpl<>(List.of(chunk), page, 1));

        var chunks = service.getPageChunks(documentId, 2, page);

        assertThat(chunks.content()).extracting("pageNumber").containsExactly(2);
        assertThat(chunks.content()).extracting("ownerId").containsExactly(OWNER);
    }

    @Test
    void someoneElsesPageIsNotFound() {
        signIn("user-2", "USER");
        var documentId = UUID.randomUUID();
        var document = document(documentId, DocumentProcessingStatus.INDEXED);
        document.setOwnerId(OWNER);
        when(storageService.getDocument(documentId)).thenReturn(document);
        var page = PageRequest.of(0, 50);

        assertThatThrownBy(() -> service.getPageChunks(documentId, 1, page))
                .isInstanceOf(DocumentNotFoundException.class);
        verify(chunkRepository, never()).findByDocumentIdAndPageNumber(any(), any(), any());
    }
}
