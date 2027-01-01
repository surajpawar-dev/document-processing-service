package com.suraj.groundly.documentprocessing.service.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.dto.CollectionRequest;
import com.suraj.groundly.documentprocessing.dto.CollectionResponse;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.entity.DocumentCollection;
import com.suraj.groundly.documentprocessing.exception.CollectionNameTakenException;
import com.suraj.groundly.documentprocessing.exception.CollectionNotFoundException;
import com.suraj.groundly.documentprocessing.exception.CollectionReadOnlyException;
import com.suraj.groundly.documentprocessing.exception.ValidationException;
import com.suraj.groundly.documentprocessing.mapper.CollectionMapper;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.CollectionRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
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

    @Test
    void theOwnerSharesACollectionWithATeammateByEmail() {
        signIn(OWNER, "Asha@Example.com");
        DocumentCollection collection = owned(UUID.randomUUID());
        when(collections.save(collection)).thenReturn(collection);

        var shared = service.share(collection.getId(), "  Ravi@Example.COM ");

        assertThat(shared.sharedWith()).containsExactly("ravi@example.com");
        assertThat(shared.ownerEmail()).isEqualTo("asha@example.com");
        assertThat(shared.readOnly()).isFalse();
    }

    @Test
    void sharingWithYourselfIsRefused() {
        signIn(OWNER, "asha@example.com");
        UUID id = owned(UUID.randomUUID()).getId();

        assertThatThrownBy(() -> service.share(id, "ASHA@example.com"))
                .isInstanceOf(ValidationException.class);
        verify(collections, never()).save(any());
    }

    @Test
    void sharingNeedsSignInToKnowWhoIsSharing() {
        signIn(OWNER);
        UUID id = owned(UUID.randomUUID()).getId();

        assertThatThrownBy(() -> service.share(id, "ravi@example.com"))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void aCollectionIsSharedWithAtMostFiftyPeople() {
        signIn(OWNER, "asha@example.com");
        DocumentCollection collection = owned(UUID.randomUUID());
        for (int i = 0; i < ApplicationConstants.MAX_COLLECTION_MEMBERS; i++) {
            collection.getSharedWith().add("member" + i + "@example.com");
        }

        UUID id = collection.getId();
        assertThatThrownBy(() -> service.share(id, "one-more@example.com"))
                .isInstanceOf(ValidationException.class);
        when(collections.save(collection)).thenReturn(collection);
        assertThat(service.share(collection.getId(), "member1@example.com").sharedWith())
                .hasSize(ApplicationConstants.MAX_COLLECTION_MEMBERS);
    }

    @Test
    void aTeammateSeesASharedCollectionReadOnly() {
        signIn("user-2", "ravi@example.com");
        DocumentCollection collection = sharedWithRavi();

        var seen = service.get(collection.getId());

        assertThat(seen.readOnly()).isTrue();
        assertThat(seen.ownerEmail()).isEqualTo("asha@example.com");
        assertThat(seen.sharedWith()).isEmpty();
    }

    @Test
    void aTeammateListsTheCollectionsSharedWithThem() {
        signIn("user-2", "ravi@example.com");
        DocumentCollection collection = sharedWithRavi();
        var page = PageRequest.of(0, 20);
        when(collections.findSharedWith("ravi@example.com", page))
                .thenReturn(new PageImpl<>(List.of(collection), page, 1));

        var listed = service.listShared(page);

        assertThat(listed.content()).singleElement().matches(CollectionResponse::readOnly);
    }

    @Test
    void withoutSignInNothingIsSharedWithTheCaller() {
        var page = PageRequest.of(0, 20);

        assertThat(service.listShared(page).totalElements()).isZero();
    }

    @Test
    void aTeammateCannotChangeOrDeleteASharedCollection() {
        signIn("user-2", "ravi@example.com");
        DocumentCollection collection = sharedWithRavi();
        UUID id = collection.getId();
        var request = new CollectionRequest("Mine now", null, List.of());

        assertThatThrownBy(() -> service.update(id, request))
                .isInstanceOf(CollectionReadOnlyException.class);
        assertThatThrownBy(() -> service.delete(id))
                .isInstanceOf(CollectionReadOnlyException.class);
        assertThatThrownBy(() -> service.share(id, "someone@example.com"))
                .isInstanceOf(CollectionReadOnlyException.class);
    }

    @Test
    void aTeammateCanLeaveASharedCollection() {
        signIn("user-2", "ravi@example.com");
        DocumentCollection collection = sharedWithRavi();

        service.unshare(collection.getId(), "Ravi@example.com");

        assertThat(collection.getSharedWith()).isEmpty();
        verify(collections).save(collection);
    }

    @Test
    void aTeammateCannotRemoveSomeoneElse() {
        signIn("user-2", "ravi@example.com");
        DocumentCollection collection = sharedWithRavi();
        collection.getSharedWith().add("meera@example.com");
        UUID id = collection.getId();

        assertThatThrownBy(() -> service.unshare(id, "meera@example.com"))
                .isInstanceOf(CollectionReadOnlyException.class);
        assertThat(collection.getSharedWith()).contains("meera@example.com");
    }

    @Test
    void theOwnerStopsSharingWithATeammate() {
        signIn(OWNER, "asha@example.com");
        DocumentCollection collection = owned(UUID.randomUUID());
        collection.getSharedWith().add("ravi@example.com");

        service.unshare(collection.getId(), "ravi@example.com");
        service.unshare(collection.getId(), "nobody@example.com");

        assertThat(collection.getSharedWith()).isEmpty();
        verify(collections).save(collection);
    }

    @Test
    void aStrangerCannotLeaveACollectionTheyAreNotIn() {
        signIn("user-3", "stranger@example.com");
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> service.unshare(id, "stranger@example.com"))
                .isInstanceOf(CollectionNotFoundException.class);
    }

    private DocumentCollection sharedWithRavi() {
        DocumentCollection collection = new DocumentCollection();
        collection.setId(UUID.randomUUID());
        collection.setOwnerId(OWNER);
        collection.setOwnerEmail("asha@example.com");
        collection.setName("Policies");
        collection.getSharedWith().add("ravi@example.com");
        when(collections.findByIdAndOwnerId(collection.getId(), "user-2"))
                .thenReturn(Optional.empty());
        when(collections.findSharedWith(collection.getId(), "ravi@example.com"))
                .thenReturn(Optional.of(collection));
        return collection;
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
        signIn(subject, null);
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
        Jwt jwt = builder.build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
