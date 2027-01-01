package com.suraj.groundly.documentprocessing.repository;

import com.suraj.groundly.documentprocessing.entity.DocumentChunk;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChunkRepository extends JpaRepository<DocumentChunk, UUID> {

    Page<DocumentChunk> findByDocumentId(UUID documentId, Pageable pageable);

    Page<DocumentChunk> findByDocumentIdAndPageNumber(
            UUID documentId, Integer pageNumber, Pageable pageable);

    void deleteByDocumentId(UUID documentId);
}
