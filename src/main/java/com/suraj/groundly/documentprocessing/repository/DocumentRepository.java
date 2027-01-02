package com.suraj.groundly.documentprocessing.repository;

import com.suraj.groundly.documentprocessing.entity.Document;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DocumentRepository extends JpaRepository<Document, UUID> {

    Optional<Document> findByChecksum(String checksum);

    long countByOwnerId(String ownerId);

    /** Every document the person owns, older versions included, oldest first. */
    List<Document> findAllByOwnerIdOrderByCreatedAtAsc(String ownerId);

    @Query("select coalesce(sum(d.sizeBytes), 0) from Document d where d.ownerId = :ownerId")
    long storageBytes(@Param("ownerId") String ownerId);

    @Query("select coalesce(sum(d.sizeBytes), 0) from Document d")
    long storageBytes();

    Page<Document> findByOwnerId(String ownerId, Pageable pageable);

    /** The newest version of each of this person's documents. */
    @Query(
            "select d from Document d where d.ownerId = :ownerId and not exists (select n.id from"
                    + " Document n where n.versionGroupId = d.versionGroupId and n.versionNumber >"
                    + " d.versionNumber)")
    Page<Document> findLatestByOwnerId(@Param("ownerId") String ownerId, Pageable pageable);

    /** The newest version of every document. */
    @Query(
            "select d from Document d where not exists (select n.id from Document n where"
                    + " n.versionGroupId = d.versionGroupId and n.versionNumber > d.versionNumber)")
    Page<Document> findLatest(Pageable pageable);

    List<Document> findByVersionGroupIdOrderByVersionNumberDesc(UUID versionGroupId);

    @Modifying(flushAutomatically = true)
    @Query(
            "update Document d set d.versionGroupId = :group, d.versionNumber = :number where d.id"
                    + " = :id")
    int setVersion(@Param("id") UUID id, @Param("group") UUID group, @Param("number") int number);

    @Modifying(flushAutomatically = true)
    @Query(
            "update Document d set d.supersededAt = :at where d.id = :id and d.supersededAt is"
                    + " null")
    int markSuperseded(@Param("id") UUID id, @Param("at") java.time.Instant at);

    /** Moves a document's collection links to another document, keeping links it already has. */
    @Modifying(flushAutomatically = true)
    @Query(
            value =
                    "insert into collection_documents (collection_id, document_id) select"
                            + " collection_id, :to from collection_documents where document_id ="
                            + " :from on conflict do nothing",
            nativeQuery = true)
    int copyCollectionLinks(@Param("from") UUID from, @Param("to") UUID to);

    @Modifying(flushAutomatically = true)
    @Query(value = "delete from collection_documents where document_id = :id", nativeQuery = true)
    int removeCollectionLinks(@Param("id") UUID id);

    /**
     * Deletes a document in one statement. Its chunks, history and collection links are removed by
     * the database's cascades, so they are not loaded first.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from Document d where d.id = :id")
    int deleteDocument(@Param("id") UUID id);
}
