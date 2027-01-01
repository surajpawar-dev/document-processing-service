package com.suraj.groundly.documentprocessing.service.metadata;

import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.service.chunker.TextChunk;

public interface MetadataGenerator {

    ChunkMetadata generate(Document document, TextChunk chunk);
}
