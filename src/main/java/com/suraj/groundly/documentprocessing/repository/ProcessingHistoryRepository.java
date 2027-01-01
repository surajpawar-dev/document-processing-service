package com.suraj.groundly.documentprocessing.repository;

import com.suraj.groundly.documentprocessing.entity.DocumentProcessingHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessingHistoryRepository
        extends JpaRepository<DocumentProcessingHistory, UUID> {

    List<DocumentProcessingHistory> findByDocumentIdOrderByCreatedAtAsc(UUID documentId);
}
