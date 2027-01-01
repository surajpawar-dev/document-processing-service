package com.suraj.groundly.documentprocessing.service.chunker;

import com.suraj.groundly.documentprocessing.enums.ChunkingStrategyType;
import com.suraj.groundly.documentprocessing.service.cleaner.CleanedDocument;
import java.util.List;

public interface ChunkingStrategy {

    ChunkingStrategyType type();

    List<TextChunk> chunk(CleanedDocument document);
}
