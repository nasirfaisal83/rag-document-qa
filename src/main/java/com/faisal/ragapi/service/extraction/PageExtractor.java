package com.faisal.ragapi.service.extraction;

import org.apache.pdfbox.pdmodel.PDDocument;

import java.awt.image.BufferedImage;

/**
 * Strategy interface for extracting text from a single PDF page.
 * Implementations must be tolerant of failure — return "" rather than throwing.
 */
public interface PageExtractor {

    /**
     * Extract text from a single page.
     *
     * @param doc       the open PDDocument — do NOT close it here
     * @param pageNum   1-based page number
     * @param pageImage pre-rendered image of the page (may be null for PDFBoxExtractor)
     * @return extracted text, or "" if this strategy cannot extract anything
     */
    String extract(PDDocument doc, int pageNum, BufferedImage pageImage);

    /** Human-readable name used in strategyUsed field and log lines. */
    String strategyName();
}
