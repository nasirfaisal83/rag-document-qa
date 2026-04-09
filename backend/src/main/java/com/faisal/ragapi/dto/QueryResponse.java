package com.faisal.ragapi.dto;

import com.faisal.ragapi.model.ScoredChunk;
import com.faisal.ragapi.service.RAGService.QueryResult;

import java.util.List;
import java.util.UUID;

public record QueryResponse(
        String           question,
        String           answer,
        double           confidence,
        List<SourceChunk> sources
) {
    public record SourceChunk(int chunkIndex, int pageNumber,
                               String text, double similarity,
                               UUID documentId, String documentName) {
        public static SourceChunk from(ScoredChunk c) {
            return new SourceChunk(c.chunkIndex(), c.pageNumber(),
                    c.chunkText(), c.similarity(),
                    c.documentId(), c.documentName());
        }
    }

    public static QueryResponse from(QueryResult result) {
        return new QueryResponse(
                result.question(), result.answer(), result.confidence(),
                result.sources().stream().map(SourceChunk::from).toList());
    }
}
