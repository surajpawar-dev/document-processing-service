package com.suraj.groundly.documentprocessing.service.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.entity.DocumentCollection;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.exception.SignInRequiredException;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.CollectionRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.deletion.DocumentDeletionService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class MyDataServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-02T10:00:00Z");
    private static final String OWNER = "user-1";

    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final CollectionRepository collections = mock(CollectionRepository.class);
    private final DocumentDeletionService deletion = mock(DocumentDeletionService.class);
    private final MyDataService service =
            new MyDataService(
                    documents,
                    collections,
                    deletion,
                    new Caller(),
                    Clock.fixed(NOW, ZoneOffset.UTC));

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void theDownloadListsTheOwnersDocumentsAndCollections() {
        signIn(OWNER, "USER", "asha@example.com");
        Document document = new Document();
        document.setId(UUID.randomUUID());
        document.setOwnerId(OWNER);
        document.setFileName("notes.pdf");
        document.setProcessingStatus(DocumentProcessingStatus.READY);
        DocumentCollection collection = new DocumentCollection();
        collection.setName("Research");
        collection.getDocumentIds().add(document.getId());
        collection.getSharedWith().add("ravi@example.com");
        when(documents.findAllByOwnerIdOrderByCreatedAtAsc(OWNER)).thenReturn(List.of(document));
        when(collections.findAllByOwnerId(OWNER)).thenReturn(List.of(collection));

        var export = service.export();

        assertThat(export.exportedAt()).isEqualTo(NOW);
        assertThat(export.documents())
                .singleElement()
                .satisfies(
                        d -> {
                            assertThat(d.fileName()).isEqualTo("notes.pdf");
                            assertThat(d.status()).isEqualTo("READY");
                        });
        assertThat(export.collections())
                .singleElement()
                .satisfies(
                        c -> {
                            assertThat(c.name()).isEqualTo("Research");
                            assertThat(c.documentIds()).containsExactly(document.getId());
                            assertThat(c.sharedWith()).containsExactly("ravi@example.com");
                        });
    }

    @Test
    void deleteRemovesCollectionsSharesAndDocumentsAndSaysWhatIsLeft() {
        signIn(OWNER, "USER", "Asha@Example.com");
        List<DocumentCollection> owned = List.of(new DocumentCollection());
        when(collections.findAllByOwnerId(OWNER)).thenReturn(owned);
        when(deletion.deleteAllOwnedBy(OWNER)).thenReturn(2);

        var result = service.delete();

        verify(collections).deleteAll(owned);
        verify(collections).removeMemberEverywhere("asha@example.com");
        assertThat(result.stillProcessing()).isEqualTo(2);
        assertThat(result.done()).isFalse();
    }

    @Test
    void anotherServiceCannotUseIt() {
        signIn("embedding-service", "SERVICE", null);

        assertThatThrownBy(service::delete).isInstanceOf(SignInRequiredException.class);
        verify(deletion, never()).deleteAllOwnedBy(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void aSignedOutCallCannotUseIt() {
        assertThatThrownBy(service::export).isInstanceOf(SignInRequiredException.class);
    }

    private static void signIn(String subject, String role, String email) {
        Jwt.Builder jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "RS256")
                        .subject(subject)
                        .claim(Caller.ROLES_CLAIM, List.of(role));
        if (email != null) {
            jwt.claim(Caller.EMAIL_CLAIM, email);
        }
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(jwt.build()));
    }
}
