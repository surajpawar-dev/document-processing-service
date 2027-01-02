package com.suraj.groundly.documentprocessing.repository;

import com.suraj.groundly.documentprocessing.entity.DocumentCollection;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CollectionRepository extends JpaRepository<DocumentCollection, UUID> {

    Page<DocumentCollection> findByOwnerId(String ownerId, Pageable pageable);

    List<DocumentCollection> findAllByOwnerId(String ownerId);

    /** Takes the person off every collection that others shared with them. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "delete from collection_shares where member_email = :email", nativeQuery = true)
    int removeMemberEverywhere(@Param("email") String email);

    Optional<DocumentCollection> findByIdAndOwnerId(UUID id, String ownerId);

    boolean existsByOwnerIdAndNameIgnoreCase(String ownerId, String name);

    boolean existsByOwnerIdAndNameIgnoreCaseAndIdNot(String ownerId, String name, UUID id);

    /** Collections shared with this email. */
    @Query(
            value = "select c from DocumentCollection c join c.sharedWith m where m = :email",
            countQuery =
                    "select count(c) from DocumentCollection c join c.sharedWith m where m = :email")
    Page<DocumentCollection> findSharedWith(@Param("email") String email, Pageable pageable);

    /** A collection shared with this email. */
    @Query(
            "select c from DocumentCollection c join c.sharedWith m"
                    + " where c.id = :id and m = :email")
    Optional<DocumentCollection> findSharedWith(@Param("id") UUID id, @Param("email") String email);

    /** Which of these documents are in a collection shared with this email. */
    @Query(
            "select distinct d from DocumentCollection c join c.sharedWith m join c.documentIds d"
                    + " where m = :email and d in :documentIds")
    List<UUID> sharedDocumentIds(
            @Param("email") String email, @Param("documentIds") Collection<UUID> documentIds);
}
