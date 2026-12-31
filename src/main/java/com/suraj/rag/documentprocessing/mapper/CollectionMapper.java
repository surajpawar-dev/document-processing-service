package com.suraj.rag.documentprocessing.mapper;

import com.suraj.rag.documentprocessing.dto.CollectionResponse;
import com.suraj.rag.documentprocessing.entity.DocumentCollection;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class CollectionMapper {

    public CollectionResponse toResponse(DocumentCollection collection) {
        return new CollectionResponse(
                collection.getId(),
                collection.getName(),
                collection.getDescription(),
                List.copyOf(collection.getDocumentIds()),
                collection.getCreatedAt(),
                collection.getUpdatedAt());
    }
}
