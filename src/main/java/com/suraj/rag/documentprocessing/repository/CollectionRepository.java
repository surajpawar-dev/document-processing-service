package com.suraj.rag.documentprocessing.repository;

import com.suraj.rag.documentprocessing.entity.DocumentCollection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CollectionRepository extends JpaRepository<DocumentCollection, UUID> {

    Page<DocumentCollection> findByOwnerId(String ownerId, Pageable pageable);

    Optional<DocumentCollection> findByIdAndOwnerId(UUID id, String ownerId);

    boolean existsByOwnerIdAndNameIgnoreCase(String ownerId, String name);

    boolean existsByOwnerIdAndNameIgnoreCaseAndIdNot(String ownerId, String name, UUID id);
}
