package com.suraj.groundly.documentprocessing.service.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.CollectionRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class DocumentAccessTest {

    private static final String MEMBER_EMAIL = "ravi@example.com";

    private final CollectionRepository collections = mock(CollectionRepository.class);
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final DocumentAccess access = new DocumentAccess(new Caller(), collections, documents);

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void theOwnerReadsTheirOwnDocument() {
        signIn("user-1", "asha@example.com");

        assertThat(access.canRead(document("user-1"))).isTrue();
        verify(collections, never()).sharedDocumentIds(any(), any());
    }

    @Test
    void aTeammateReadsADocumentSharedWithThemThroughACollection() {
        signIn("user-2", MEMBER_EMAIL);
        Document document = document("user-1");
        when(collections.sharedDocumentIds(MEMBER_EMAIL, List.of(document.getId())))
                .thenReturn(List.of(document.getId()));

        assertThat(access.canRead(document)).isTrue();
    }

    @Test
    void someoneElsesUnsharedDocumentCannotBeRead() {
        signIn("user-2", MEMBER_EMAIL);
        Document document = document("user-1");
        when(collections.sharedDocumentIds(any(), any())).thenReturn(List.of());

        assertThat(access.canRead(document)).isFalse();
    }

    @Test
    void withoutAnEmailNothingCountsAsShared() {
        signIn("user-2", null);

        assertThat(access.canRead(document("user-1"))).isFalse();
        verify(collections, never()).sharedDocumentIds(any(), any());
    }

    @Test
    void readableKeepsOwnAndSharedDocumentsInTheOrderAsked() {
        signIn("user-2", MEMBER_EMAIL);
        Document own = document("user-2");
        Document shared = document("user-1");
        Document hidden = document("user-3");
        UUID missing = UUID.randomUUID();
        when(documents.findAllById(any())).thenReturn(List.of(own, shared, hidden));
        when(collections.sharedDocumentIds(
                        MEMBER_EMAIL, List.of(shared.getId(), hidden.getId(), missing)))
                .thenReturn(List.of(shared.getId()));

        var readable =
                access.readable(
                        List.of(shared.getId(), hidden.getId(), own.getId(), missing, own.getId()));

        assertThat(readable).containsExactly(shared.getId(), own.getId());
    }

    @Test
    void anEmptyListNeedsNoLookup() {
        assertThat(access.readable(List.of())).isEmpty();
        verify(documents, never()).findAllById(any());
    }

    private static Document document(String owner) {
        Document document = new Document();
        document.setId(UUID.randomUUID());
        document.setOwnerId(owner);
        return document;
    }

    private static void signIn(String subject, String email) {
        Jwt.Builder builder =
                Jwt.withTokenValue("token")
                        .header("alg", "RS256")
                        .subject(subject)
                        .claim(Caller.ROLES_CLAIM, List.of("USER"));
        if (email != null) {
            builder.claim(Caller.EMAIL_CLAIM, email);
        }
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(builder.build()));
    }
}
