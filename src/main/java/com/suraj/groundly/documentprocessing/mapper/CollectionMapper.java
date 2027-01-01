package com.suraj.groundly.documentprocessing.mapper;

import com.suraj.groundly.documentprocessing.dto.CollectionResponse;
import com.suraj.groundly.documentprocessing.entity.DocumentCollection;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class CollectionMapper {

    /** A collection as its owner sees it, with who it is shared with. */
    public CollectionResponse toResponse(DocumentCollection collection) {
        return response(collection, false, List.copyOf(collection.getSharedWith()));
    }

    /** A collection as a teammate it was shared with sees it, without the other teammates. */
    public CollectionResponse toSharedResponse(DocumentCollection collection) {
        return response(collection, true, List.of());
    }

    private static CollectionResponse response(
            DocumentCollection collection, boolean readOnly, List<String> sharedWith) {
        return new CollectionResponse(
                collection.getId(),
                collection.getName(),
                collection.getDescription(),
                List.copyOf(collection.getDocumentIds()),
                collection.getCreatedAt(),
                collection.getUpdatedAt(),
                readOnly,
                collection.getOwnerEmail(),
                sharedWith);
    }
}
