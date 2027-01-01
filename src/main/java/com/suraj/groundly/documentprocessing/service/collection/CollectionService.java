package com.suraj.groundly.documentprocessing.service.collection;

import com.suraj.groundly.documentprocessing.dto.CollectionRequest;
import com.suraj.groundly.documentprocessing.dto.CollectionResponse;
import com.suraj.groundly.documentprocessing.dto.PagedResponse;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

/**
 * Named groups of the caller's own documents. Each person sees their own collections and those
 * teammates shared with them; a shared collection can be searched but only its owner changes it.
 */
public interface CollectionService {

    PagedResponse<CollectionResponse> list(Pageable pageable);

    /** Collections teammates shared with the caller, to read only. */
    PagedResponse<CollectionResponse> listShared(Pageable pageable);

    /** One of the caller's collections, or one shared with them. */
    CollectionResponse get(UUID collectionId);

    CollectionResponse create(CollectionRequest request);

    CollectionResponse update(UUID collectionId, CollectionRequest request);

    void delete(UUID collectionId);

    /** Shares the caller's collection read-only with a teammate, by their sign-in email. */
    CollectionResponse share(UUID collectionId, String email);

    /**
     * Stops sharing a collection with a teammate. The owner may remove anyone; a teammate may
     * remove only themselves, to leave a collection shared with them.
     */
    void unshare(UUID collectionId, String email);
}
