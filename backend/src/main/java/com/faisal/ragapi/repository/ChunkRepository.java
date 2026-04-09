package com.faisal.ragapi.repository;

import com.faisal.ragapi.model.Chunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ChunkRepository extends JpaRepository<Chunk, UUID> {

    /** Delete all chunks belonging to a document */
    @Modifying
    @Query("DELETE FROM Chunk c WHERE c.documentId = :documentId")
    void deleteByDocumentId(@Param("documentId") UUID documentId);

    /** Count chunks for a document */
    long countByDocumentId(UUID documentId);

    /**
     * Core vector similarity search.
     * Uses PgVector cosine distance operator (<=>).
     * Returns top-K chunks for a given document, ordered by similarity DESC.
     *
     * NOTE: :queryEmbedding must be cast to vector in the query.
     * The CAST is required because Spring Data passes it as a string.
     */
    @Query(value = """
            SELECT c.id, c.document_id, c.chunk_index, c.page_number,
                   c.chunk_text, c.token_count, c.embedding, c.created_at,
                   1 - (c.embedding <=> CAST(:queryEmbedding AS vector)) AS similarity
            FROM   document_chunks c
            WHERE  c.document_id = :documentId
              AND  1 - (c.embedding <=> CAST(:queryEmbedding AS vector)) >= :minSimilarity
            ORDER  BY c.embedding <=> CAST(:queryEmbedding AS vector)
            LIMIT  :topK
            """, nativeQuery = true)
    List<Object[]> findSimilarChunks(
            @Param("documentId")     UUID   documentId,
            @Param("queryEmbedding") String queryEmbedding,
            @Param("topK")           int    topK,
            @Param("minSimilarity")  double minSimilarity
    );

    /** Cross-document similarity search across all READY documents. */
    @Query(value = """
            SELECT c.id, c.document_id, c.chunk_index, c.page_number,
                   c.chunk_text, c.token_count, c.embedding, c.created_at,
                   1 - (c.embedding <=> CAST(:queryEmbedding AS vector)) AS similarity,
                   d.original_name
            FROM   document_chunks c
            JOIN   documents d ON c.document_id = d.id
            WHERE  d.status = 'READY'
              AND  1 - (c.embedding <=> CAST(:queryEmbedding AS vector)) >= :minSimilarity
            ORDER  BY c.embedding <=> CAST(:queryEmbedding AS vector)
            LIMIT  :topK
            """, nativeQuery = true)
    List<Object[]> findSimilarChunksGlobal(
            @Param("queryEmbedding") String queryEmbedding,
            @Param("topK")           int    topK,
            @Param("minSimilarity")  double minSimilarity
    );
}
