package com.suraj.groundly.documentprocessing.service.version;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.dto.DocumentDeletedEvent;
import com.suraj.groundly.documentprocessing.dto.DocumentVersionResponse;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.exception.ValidationException;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.CollectionRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import com.suraj.groundly.documentprocessing.service.event.DocumentEventPublisher;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class DocumentVersionServiceTest {

    private static final String OWNER = "user-1";
    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");

    private final DocumentRepository repository = mock(DocumentRepository.class);
    private final DocumentEventPublisher events = mock(DocumentEventPublisher.class);
    private final Caller caller = new Caller();
    private final DocumentVersionService service =
            new DocumentVersionService(
                    repository,
                    events,
                    new DocumentAccess(caller, mock(CollectionRepository.class), repository),
                    caller,
                    Clock.fixed(NOW, ZoneOffset.UTC));

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void anUploadBecomesVersionTwoAndReplacesVersionOneOnceIndexed() {
        Document first = document(OWNER, DocumentProcessingStatus.INDEXED);
        Document upload = document(OWNER, DocumentProcessingStatus.INDEXED);
        stub(first, upload);
        when(repository.findByVersionGroupIdOrderByVersionNumberDesc(first.getId()))
                .thenReturn(List.of(upload, first));
        signIn(OWNER);

        List<DocumentVersionResponse> versions = service.addVersion(first.getId(), upload.getId());

        assertThat(first.getVersionGroupId()).isEqualTo(first.getId());
        assertThat(upload.getVersionGroupId()).isEqualTo(first.getId());
        assertThat(upload.getVersionNumber()).isEqualTo(2);
        assertThat(first.getSupersededAt()).isEqualTo(NOW);
        verify(repository).copyCollectionLinks(first.getId(), upload.getId());
        verify(repository).removeCollectionLinks(first.getId());
        ArgumentCaptor<DocumentDeletedEvent> removed =
                ArgumentCaptor.forClass(DocumentDeletedEvent.class);
        verify(events).publishDocumentDeleted(removed.capture());
        assertThat(removed.getValue().documentId()).isEqualTo(first.getId());
        assertThat(versions)
                .extracting(
                        DocumentVersionResponse::versionNumber, DocumentVersionResponse::current)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(2, true),
                        org.assertj.core.groups.Tuple.tuple(1, false));
    }

    @Test
    void theOldVersionKeepsAnsweringWhileTheNewOneIsProcessed() {
        Document first = document(OWNER, DocumentProcessingStatus.INDEXED);
        Document upload = document(OWNER, DocumentProcessingStatus.CHUNKING);
        stub(first, upload);
        when(repository.findByVersionGroupIdOrderByVersionNumberDesc(first.getId()))
                .thenReturn(List.of(upload, first));
        signIn(OWNER);

        List<DocumentVersionResponse> versions = service.addVersion(first.getId(), upload.getId());

        assertThat(first.getSupersededAt()).isNull();
        verify(events, never()).publishDocumentDeleted(any());
        assertThat(versions.get(1).current()).isTrue();
        assertThat(versions.get(0).current()).isFalse();
    }

    @Test
    void someoneElsesDocumentCannotBeReplaced() {
        Document first = document("someone-else", DocumentProcessingStatus.INDEXED);
        Document upload = document(OWNER, DocumentProcessingStatus.INDEXED);
        stub(first, upload);
        signIn(OWNER);

        assertThatThrownBy(() -> service.addVersion(first.getId(), upload.getId()))
                .isInstanceOf(DocumentNotFoundException.class);
        assertThat(upload.getVersionGroupId()).isNull();
    }

    @Test
    void onlyTheNewestVersionCanBeReplacedAndNotByItself() {
        Document first = document(OWNER, DocumentProcessingStatus.INDEXED);
        Document second = document(OWNER, DocumentProcessingStatus.INDEXED);
        Document upload = document(OWNER, DocumentProcessingStatus.INDEXED);
        first.setVersionGroupId(first.getId());
        second.setVersionGroupId(first.getId());
        second.setVersionNumber(2);
        stub(first, second, upload);
        when(repository.findByVersionGroupIdOrderByVersionNumberDesc(first.getId()))
                .thenReturn(List.of(second, first));
        signIn(OWNER);

        assertThatThrownBy(() -> service.addVersion(first.getId(), upload.getId()))
                .isInstanceOf(ValidationException.class)
                .hasMessage(DocumentVersionService.NOT_NEWEST);
        assertThatThrownBy(() -> service.addVersion(upload.getId(), upload.getId()))
                .isInstanceOf(ValidationException.class)
                .hasMessage(DocumentVersionService.SAME_DOCUMENT);
        assertThatThrownBy(() -> service.addVersion(upload.getId(), second.getId()))
                .isInstanceOf(ValidationException.class)
                .hasMessage(DocumentVersionService.ALREADY_VERSIONED);
    }

    @Test
    void aDocumentThatWasNeverReplacedHasOneVersion() {
        Document only = document(OWNER, DocumentProcessingStatus.INDEXED);
        stub(only);
        signIn(OWNER);

        assertThat(service.versions(only.getId()))
                .singleElement()
                .satisfies(version -> assertThat(version.current()).isTrue());
    }

    @Test
    void indexingADocumentWithoutVersionsChangesNothing() {
        Document only = document(OWNER, DocumentProcessingStatus.INDEXED);
        stub(only);

        service.supersedeOlder(only.getId());

        verify(events, never()).publishDocumentDeleted(any());
    }

    @org.junit.jupiter.api.BeforeEach
    void updatesSucceed() {
        when(repository.markSuperseded(any(), any())).thenReturn(1);
    }

    private void stub(Document... documents) {
        for (Document document : documents) {
            when(repository.findById(document.getId())).thenReturn(Optional.of(document));
        }
    }

    private static Document document(String owner, DocumentProcessingStatus status) {
        Document document = new Document();
        document.setId(UUID.randomUUID());
        document.setOwnerId(owner);
        document.setFileName("policy.pdf");
        document.setProcessingStatus(status);
        return document;
    }

    private static void signIn(String subject) {
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject(subject)
                        .claim(Caller.ROLES_CLAIM, List.of("USER"))
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
