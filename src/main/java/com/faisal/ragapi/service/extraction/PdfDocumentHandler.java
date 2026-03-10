package com.faisal.ragapi.service.extraction;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * DocumentHandler for PDF files.
 * Owns the PDDocument lifecycle and runs the per-page strategy waterfall:
 *   PDFBox → Tesseract OCR → GPT-4o-mini Vision
 *
 * The page image is rendered lazily — only when PDFBox fails — so digital PDFs
 * never pay the rendering cost.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PdfDocumentHandler implements DocumentHandler {

    private final PDFBoxExtractor    pdfBoxExtractor;
    private final TesseractExtractor tesseractExtractor;
    private final VisionExtractor    visionExtractor;

    @Value("${rag.extraction.min-text-length:50}")
    private int minTextLength;

    @Value("${rag.extraction.pdf.render-dpi:150}")
    private float renderDpi;

    @Override
    public boolean supports(String filename, String mimeType) {
        if (filename != null && filename.toLowerCase().endsWith(".pdf")) return true;
        return "application/pdf".equalsIgnoreCase(mimeType);
    }

    @Override
    public List<PageExtractionResult> extract(byte[] fileBytes) throws IOException {
        List<PageExtractionResult> results = new ArrayList<>();

        try (PDDocument pdf = Loader.loadPDF(fileBytes)) {
            PDFRenderer renderer = new PDFRenderer(pdf);
            int totalPages = pdf.getNumberOfPages();

            for (int p = 1; p <= totalPages; p++) {
                PageExtractionResult result = extractPage(pdf, renderer, p);
                if (!result.text().isEmpty()) {
                    results.add(result);
                }
                log.info("Page {}/{}: strategy={}, chars={}",
                        p, totalPages, result.strategyUsed(), result.text().length());
            }
        }

        return results;
    }

    private PageExtractionResult extractPage(PDDocument pdf, PDFRenderer renderer, int pageNum) {
        // Strategy 1: PDFBox — free, instant, perfect for digital PDFs
        String text = pdfBoxExtractor.extract(pdf, pageNum, null);
        if (text.length() > minTextLength) {
            return new PageExtractionResult(pageNum, text, pdfBoxExtractor.strategyName());
        }

        // Render the page image once — shared by Tesseract and Vision if needed
        BufferedImage pageImage = renderPage(renderer, pageNum);

        // Strategy 2: Tesseract OCR — local, no API cost, good for clean scans
        text = tesseractExtractor.extract(pdf, pageNum, pageImage);
        if (text.length() > minTextLength) {
            return new PageExtractionResult(pageNum, text, tesseractExtractor.strategyName());
        }

        // Strategy 3: GPT-4o-mini Vision — last resort for complex layouts and diagrams
        text = visionExtractor.extract(pdf, pageNum, pageImage);
        if (text.length() > minTextLength) {
            return new PageExtractionResult(pageNum, text, visionExtractor.strategyName());
        }

        // All strategies failed — page will be skipped
        return new PageExtractionResult(pageNum, "", "EMPTY");
    }

    private BufferedImage renderPage(PDFRenderer renderer, int pageNum) {
        try {
            // PDFRenderer uses 0-based page index; pageNum is 1-based
            return renderer.renderImageWithDPI(pageNum - 1, renderDpi);
        } catch (IOException e) {
            log.warn("Could not render page {} to image: {}", pageNum, e.getMessage());
            return null;
        }
    }
}
