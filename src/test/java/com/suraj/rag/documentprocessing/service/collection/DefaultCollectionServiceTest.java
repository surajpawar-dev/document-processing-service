package com.suraj.rag.documentprocessing.service.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.rag.documentprocessing.constants.ApplicationConstants;
import com.suraj.rag.documentprocessing.dto.CollectionRequest;
import com.suraj.rag.documentprocessing.entity.Document;
import com.suraj.rag.documentprocessing.entity.DocumentCollection;
import com.suraj.rag.documentprocessing.exception.CollectionNameTakenException;
import com.suraj.rag.documentprocessing.exception.CollectionNotFoundException;
import com.suraj.rag.documentprocessing.exception.ValidationException;
import com.suraj.rag.documentprocessing.mapper.CollectionMapper;
import com.suraj.rag.documentprocessing.platform.security.Caller;
import com.suraj.rag.documentprocessing.repository.CollectionRepository;
import com.suraj.rag.documentprocessing.repository.DocumentRepository;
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

class DefaultCollectionServiceTest {

    private static final String OWNER = "user-1";

    private final CollectionRepository collections = mock(CollectionRepository.class);
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final DefaultCollectionService service =
            new DefaultCollectionService(
                    collections, documents, new CollectionMapper(), new Caller());

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aCollectionIsCreatedForTheSignedInPerson() {
        signIn(OWNER);
        UUID documentId = visibleDocument(OWNER);
        when(collections.save(any())).thenAnswer(call -> withId(call.getArgument(0)));

        var created =
                service.create(
                        new CollectionRequest(
                                "  Policies ", "HR", List.of(documentId, documentId)));

        assertThat(created.name()).isEqualTo("Policies");
        assertThat(created.documentIds()).containsExactly(documentId);
        assertThat(created.id()).isNotNull();
    }

    @Test
    void withoutLoginCollectionsBelongToTheLocalOwner() {
        var page = PageRequest.of(0, 20);
        when(collections.findByOwnerId(ApplicationConstants.LOCAL_OWNER, page))
                .thenReturn(new PageImpl<>(List.of(), page, 0));

        assertThat(service.list(page).totalElements()).isZero();
    }

    @Test
    void aDuplicateNameIsRefused() {
        signIn(OWNER);
        when(collections.existsByOwnerIdAndNameIgnoreCase(OWNER, "Policies")).thenReturn(true);
        CollectionRequest request = new CollectionRequest("Policies", null, null);

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(CollectionNameTakenException.class);
        verify(collections, never()).save(any());
    }

    @Test
    void someoneElsesDocumentCannotBeAdded() {
        signIn(OWNER);
        UUID theirs = visibleDocument("user-2");
        UUID unknown = UUID.randomUUID();
        CollectionRequest request = new CollectionRequest("Mine", null, List.of(theirs, unknown));

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining(theirs.toString())
                .hasMessageContaining(unknown.toString());
    }

    @Test
    void aCollectionIsRenamedAndItsDocumentsReplaced() {
        signIn(OWNER);
        DocumentCollection existing = owned(UUID.randomUUID());
        existing.getDocumentIds().add(UUID.randomUUID());
        when(collections.save(existing)).thenReturn(existing);

        var updated =
                service.update(
                        existing.getId(), new CollectionRequest("Renamed", "new", List.of()));

        assertThat(updated.name()).isEqualTo("Renamed");
        assertThat(updated.description()).isEqualTo("new");
        assertThat(updated.documentIds()).isEmpty();
    }

    @Test
    void renamingToAnotherCollectionsNameIsRefused() {
        signIn(OWNER);
        DocumentCollection existing = owned(UUID.randomUUID());
        when(collections.existsByOwnerIdAndNameIgnoreCaseAndIdNot(OWNER, "Taken", existing.getId()))
                .thenReturn(true);
        UUID id = existing.getId();
        CollectionRequest request = new CollectionRequest("Taken", null, null);

        assertThatThrownBy(() -> service.update(id, request))
                .isInstanceOf(CollectionNameTakenException.class);
    }

    @Test
    void aCollectionIsReadAndDeletedByItsOwner() {
        signIn(OWNER);
        DocumentCollection existing = owned(UUID.randomUUID());

        assertThat(service.get(existing.getId()).name()).isEqualTo("Existing");
        service.delete(existing.getId());

        verify(collections).delete(existing);
    }

    @Test
    void someoneElsesCollectionIsNotFound() {
        signIn("user-2");
        UUID id = UUID.randomUUID();
        when(collections.findByIdAndOwnerId(id, "user-2")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id)).isInstanceOf(CollectionNotFoundException.class);
    }

    private DocumentCollection owned(UUID id) {
        DocumentCollection collection = new DocumentCollection();
        collection.setId(id);
        collection.setOwnerId(OWNER);
        collection.setName("Existing");
        when(collections.findByIdAndOwnerId(id, OWNER)).thenReturn(Optional.of(collection));
        return collection;
    }

    private UUID visibleDocument(String owner) {
        UUID id = UUID.randomUUID();
        Document document = new Document();
        document.setId(id);
        document.setOwnerId(owner);
        when(documents.findAllById(any())).thenReturn(List.of(document));
        return id;
    }

    private static DocumentCollection withId(DocumentCollection collection) {
        collection.setId(UUID.randomUUID());
        return collection;
    }

    private static void signIn(String subject) {
        Jwt jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "RS256")
                        .subject(subject)
                        .claim(Caller.ROLES_CLAIM, List.of("USER"))
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
