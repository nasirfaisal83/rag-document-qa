package com.faisal.ragapi.service.extraction;

/**
 * Result of extracting text from a single document page.
 * strategyUsed is logged for observability but never stored in the database.
 */
public record PageExtractionResult(
        int    pageNum,
        String text,
        String strategyUsed   // "PDFBOX" | "TESSERACT" | "VISION" | "EMPTY"
) {}
