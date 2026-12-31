package com.suraj.rag.documentprocessing.service.collection;

import com.suraj.rag.documentprocessing.dto.CollectionRequest;
import com.suraj.rag.documentprocessing.dto.CollectionResponse;
import com.suraj.rag.documentprocessing.dto.PagedResponse;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

/** Named groups of the caller's own documents. Each person sees only their own collections. */
public interface CollectionService {

    PagedResponse<CollectionResponse> list(Pageable pageable);

    CollectionResponse get(UUID collectionId);

    CollectionResponse create(CollectionRequest request);

    CollectionResponse update(UUID collectionId, CollectionRequest request);

    void delete(UUID collectionId);
}
