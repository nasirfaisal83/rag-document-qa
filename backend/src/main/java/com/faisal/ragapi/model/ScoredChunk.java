package com.faisal.ragapi.model;

/** A retrieved chunk with its cosine similarity score */
public record ScoredChunk(
        int    chunkIndex,
        int    pageNumber,
        String chunkText,
        double similarity
) {}
