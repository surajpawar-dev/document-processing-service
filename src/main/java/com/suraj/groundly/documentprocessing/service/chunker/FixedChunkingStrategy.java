package com.suraj.groundly.documentprocessing.service.chunker;

import com.suraj.groundly.documentprocessing.enums.ChunkingStrategyType;
import com.suraj.groundly.documentprocessing.exception.ChunkingException;
import com.suraj.groundly.documentprocessing.properties.ChunkingProperties;
import com.suraj.groundly.documentprocessing.service.cleaner.CleanedDocument;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FixedChunkingStrategy implements ChunkingStrategy {

    private final ChunkingProperties properties;

    @Override
    public ChunkingStrategyType type() {
        return ChunkingStrategyType.FIXED;
    }

    @Override
    public List<TextChunk> chunk(CleanedDocument document) {
        try {
            var text = ChunkingSupport.normalizeText(document.text());
            var chunks = ChunkingSupport.fixedWindows(text, properties);
            return ChunkingSupport.toChunks(chunks, text, type());
        } catch (RuntimeException ex) {
            throw new ChunkingException("Unable to chunk document using fixed-size strategy", ex);
        }
    }
}
