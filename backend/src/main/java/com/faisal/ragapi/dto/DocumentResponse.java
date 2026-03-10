package com.faisal.ragapi.dto;

import com.faisal.ragapi.model.Document;
import com.faisal.ragapi.model.DocumentStatus;

import java.time.LocalDateTime;
import java.util.UUID;

public record DocumentResponse(
        UUID           documentId,
        String         filename,
        Long           fileSize,
        Integer        totalChunks,
        DocumentStatus status,
        String         errorMessage,
        LocalDateTime  createdAt
) {
    public static DocumentResponse from(Document doc) {
        return new DocumentResponse(
                doc.getId(), doc.getOriginalName(), doc.getFileSize(),
                doc.getTotalChunks(), doc.getStatus(),
                doc.getErrorMessage(), doc.getCreatedAt());
    }
}
