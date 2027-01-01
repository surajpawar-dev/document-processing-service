package com.suraj.groundly.documentprocessing.service.usage;

import com.suraj.groundly.documentprocessing.dto.DocumentUsageResponse;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Totals the caller's documents and storage. With login off everything counts as one person's. */
@Service
@RequiredArgsConstructor
public class DocumentUsageService {

    private final Caller caller;
    private final DocumentRepository documentRepository;

    @Transactional(readOnly = true)
    public DocumentUsageResponse usage() {
        return caller.id()
                .map(
                        owner ->
                                new DocumentUsageResponse(
                                        documentRepository.countByOwnerId(owner),
                                        documentRepository.storageBytes(owner)))
                .orElseGet(
                        () ->
                                new DocumentUsageResponse(
                                        documentRepository.count(),
                                        documentRepository.storageBytes()));
    }
}
