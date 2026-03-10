package com.faisal.ragapi.repository;

import com.faisal.ragapi.model.Document;
import com.faisal.ragapi.model.DocumentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<Document, UUID> {
    List<Document> findAllByOrderByCreatedAtDesc();
    List<Document> findByStatus(DocumentStatus status);
    boolean existsByOriginalName(String originalName);
}
