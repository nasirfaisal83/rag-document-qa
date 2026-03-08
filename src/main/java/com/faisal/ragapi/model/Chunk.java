package com.faisal.ragapi.model;

import com.faisal.ragapi.config.FloatArrayToVectorConverter;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "document_chunks")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Chunk {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    @Column(name = "chunk_index", nullable = false)
    private Integer chunkIndex;

    @Column(name = "page_number")
    private Integer pageNumber;

    @Column(name = "chunk_text", columnDefinition = "TEXT", nullable = false)
    private String chunkText;

    @Column(name = "token_count")
    private Integer tokenCount;

    // Stored as float[] — mapped to PgVector's vector type via custom converter
    @Column(name = "embedding", columnDefinition = "vector(1536)")
    @Convert(converter = FloatArrayToVectorConverter.class)
    @org.hibernate.annotations.ColumnTransformer(write = "?::vector")
    private float[] embedding;

    @Builder.Default
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
