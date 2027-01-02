package com.suraj.groundly.documentprocessing.service.deletion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.dto.DocumentDeletedEvent;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.exception.DocumentBusyException;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.event.DocumentEventPublisher;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class DefaultDocumentDeletionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-31T10:00:00Z");
    private static final String OWNER = "user-1";

    private final DocumentRepository repository = mock(DocumentRepository.class);
    private final DocumentEventPublisher publisher = mock(DocumentEventPublisher.class);
    private final ApplicationEventPublisher applicationEvents =
            mock(ApplicationEventPublisher.class);
    private final DefaultDocumentDeletionService service =
            new DefaultDocumentDeletionService(
                    repository,
                    publisher,
                    applicationEvents,
                    new Caller(),
                    Clock.fixed(NOW, ZoneOffset.UTC));

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void theOwnerDeletesTheDocumentAndItsVectorsAndFileFollow() {
        signIn(OWNER, "USER");
        UUID id = stored(DocumentProcessingStatus.INDEXED, OWNER);

        service.delete(id);

        verify(repository).deleteDocument(id);
        verify(publisher).publishDocumentDeleted(new DocumentDeletedEvent(id, OWNER, NOW));
        verify(applicationEvents).publishEvent(new StoredFileRemoval(id, "docs", "key.pdf"));
    }

    @Test
    void deletingEverythingAnOwnerHasLeavesDocumentsThatAreStillProcessing() {
        Document ready = document(DocumentProcessingStatus.READY);
        Document busy = document(DocumentProcessingStatus.CHUNKING);
        when(repository.findAllByOwnerIdOrderByCreatedAtAsc(OWNER))
                .thenReturn(List.of(ready, busy));

        int left = service.deleteAllOwnedBy(OWNER);

        assertThat(left).isEqualTo(1);
        verify(repository).deleteDocument(ready.getId());
        verify(repository, never()).deleteDocument(busy.getId());
        verify(publisher)
                .publishDocumentDeleted(new DocumentDeletedEvent(ready.getId(), OWNER, NOW));
    }

    @Test
    void someoneElsesDocumentIsNotFound() {
        signIn("user-2", "USER");
        UUID id = stored(DocumentProcessingStatus.READY, OWNER);

        assertThatThrownBy(() -> service.delete(id)).isInstanceOf(DocumentNotFoundException.class);
        verify(repository, never()).deleteDocument(any());
        verify(publisher, never()).publishDocumentDeleted(any());
    }

    @Test
    void anUnknownDocumentIsNotFound() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(id)).isInstanceOf(DocumentNotFoundException.class);
    }

    @ParameterizedTest
    @EnumSource(
            value = DocumentProcessingStatus.class,
            names = {"RECEIVED", "READING", "CHUNKING", "STORING"})
    void aDocumentBeingProcessedIsBusy(DocumentProcessingStatus status) {
        UUID id = stored(status, OWNER);

        assertThatThrownBy(() -> service.delete(id)).isInstanceOf(DocumentBusyException.class);
        verify(repository, never()).deleteDocument(any());
    }

    @Test
    void aFailedDocumentCanBeDeleted() {
        UUID id = stored(DocumentProcessingStatus.FAILED, OWNER);

        service.delete(id);

        verify(repository).deleteDocument(id);
        assertThat(DocumentProcessingStatus.FAILED.inProgress()).isFalse();
    }

    private static Document document(DocumentProcessingStatus status) {
        Document document = new Document();
        document.setId(UUID.randomUUID());
        document.setOwnerId(OWNER);
        document.setProcessingStatus(status);
        document.setSourceBucket("docs");
        document.setSourceKey("key.pdf");
        return document;
    }

    private UUID stored(DocumentProcessingStatus status, String owner) {
        UUID id = UUID.randomUUID();
        Document document = new Document();
        document.setId(id);
        document.setOwnerId(owner);
        document.setProcessingStatus(status);
        document.setSourceBucket("docs");
        document.setSourceKey("key.pdf");
        when(repository.findById(id)).thenReturn(Optional.of(document));
        return id;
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
}
