package com.faisal.ragapi.service.extraction;

import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;

/**
 * Strategy 1: extract text using PDFBox.
 * Works perfectly for digitally-created PDFs. Returns "" for scanned (image-only) pages.
 */
@Component
@Slf4j
public class PDFBoxExtractor implements PageExtractor {

    @Override
    public String extract(PDDocument doc, int pageNum, BufferedImage pageImage) {
        try {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setStartPage(pageNum);
            stripper.setEndPage(pageNum);
            return stripper.getText(doc).strip();
        } catch (Exception e) {
            log.warn("PDFBox extraction failed on page {}: {}", pageNum, e.getMessage());
            return "";
        }
    }

    @Override
    public String strategyName() { return "PDFBOX"; }
}
