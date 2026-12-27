package com.kairos.module.context_engine.domain.model.progress;

import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;
import java.util.List;

public record SourceProgressUpload(
        Source source,
        int totalChunks,
        int pendingChunks,
        int processingChunks,
        int completedChunks,
        int failedChunks
) {
    public SourceProgressUpload(Source source, int totalChunks, int processedChunks) {
        this(source, totalChunks, totalChunks - processedChunks, 0, processedChunks, 0);
    }

    public static SourceProgressUpload of(Source source, List<Chunk> chunks) {
        return new SourceProgressUpload(
                source,
                chunks.size(),
                count(chunks, ChunkProcessingStatus.PENDING),
                count(chunks, ChunkProcessingStatus.PROCESSING),
                count(chunks, ChunkProcessingStatus.COMPLETED),
                count(chunks, ChunkProcessingStatus.FAILED)
        );
    }

    private static int count(List<Chunk> chunks, ChunkProcessingStatus status) {
        return (int) chunks.stream().filter(chunk -> chunk.getProcessingStatus() == status).count();
    }

    public SourceProcessingStatus status() {
        if (processingChunks > 0) {
            return SourceProcessingStatus.PROCESSING;
        }
        if (failedChunks > 0) {
            return SourceProcessingStatus.FAILED;
        }
        if (totalChunks > 0 && completedChunks == totalChunks) {
            return SourceProcessingStatus.COMPLETED;
        }
        return SourceProcessingStatus.PENDING;
    }

    public int processedChunks() {
        return completedChunks;
    }
}
