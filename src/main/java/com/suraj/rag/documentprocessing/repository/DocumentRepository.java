package com.suraj.rag.documentprocessing.repository;

import com.suraj.rag.documentprocessing.entity.Document;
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

    @Query("select coalesce(sum(d.sizeBytes), 0) from Document d where d.ownerId = :ownerId")
    long storageBytes(@Param("ownerId") String ownerId);

    @Query("select coalesce(sum(d.sizeBytes), 0) from Document d")
    long storageBytes();

    Page<Document> findByOwnerId(String ownerId, Pageable pageable);

    /**
     * Deletes a document in one statement. Its chunks, history and collection links are removed by
     * the database's cascades, so they are not loaded first.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from Document d where d.id = :id")
    int deleteDocument(@Param("id") UUID id);
}
