package com.faisal.ragapi.service.extraction;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;

/**
 * Strategy 2: OCR fallback using Tesseract for scanned (image-only) pages.
 *
 * Gracefully disabled if Tesseract is not installed — the app starts normally
 * and this strategy is skipped, falling through to Vision.
 *
 * Installation: macOS → `brew install tesseract`
 *               Linux → `apt install tesseract-ocr tesseract-ocr-eng`
 */
@Component
@Slf4j
public class TesseractExtractor implements PageExtractor {

    @Value("${rag.extraction.tesseract.datapath:}")
    private String tessDataPath;

    @Value("${rag.extraction.tesseract.language:eng}")
    private String tessLanguage;

    private boolean available = false;

    @PostConstruct
    public void init() {
        try {
            // Build a probe instance — will throw if native library or tessdata is missing
            buildTesseract();
            available = true;
            log.info("Tesseract OCR initialized (datapath='{}', lang='{}')",
                    tessDataPath.isEmpty() ? "<system default>" : tessDataPath, tessLanguage);
        } catch (Exception e) {
            available = false;
            log.warn("Tesseract OCR not available — OCR strategy will be skipped. " +
                     "Cause: {}", e.getMessage());
        }
    }

    @Override
    public String extract(PDDocument doc, int pageNum, BufferedImage pageImage) {
        if (!available || pageImage == null) return "";
        try {
            // New instance per page — tess4j is not thread-safe
            return buildTesseract().doOCR(pageImage).strip();
        } catch (TesseractException e) {
            log.warn("Tesseract OCR failed on page {}: {}", pageNum, e.getMessage());
            return "";
        }
    }

    @Override
    public String strategyName() { return "TESSERACT"; }

    private Tesseract buildTesseract() {
        Tesseract t = new Tesseract();
        if (!tessDataPath.isEmpty()) t.setDatapath(tessDataPath);
        t.setLanguage(tessLanguage);
        return t;
    }
}
