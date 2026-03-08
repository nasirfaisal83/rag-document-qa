package com.faisal.ragapi.model;

public enum DocumentStatus {
    PROCESSING, // PDF is being parsed and chunked
    READY,      // All chunks embedded and stored — queryable
    FAILED      // Ingestion failed; see errorMessage field
}
