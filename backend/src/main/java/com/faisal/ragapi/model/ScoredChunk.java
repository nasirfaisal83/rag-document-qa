package com.faisal.ragapi.model;

import java.util.UUID;

/** A retrieved chunk with its cosine similarity score */
public record ScoredChunk(
        int    chunkIndex,
        int    pageNumber,
        String chunkText,
        double similarity,
        UUID   documentId,
        String documentName
) {}
