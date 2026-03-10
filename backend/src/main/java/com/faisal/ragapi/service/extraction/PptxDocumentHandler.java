package com.faisal.ragapi.service.extraction;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xslf.usermodel.*;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * DocumentHandler for PowerPoint (.pptx) files.
 * Extracts text from each slide: titles, body text, and table cells.
 * Each slide becomes one PageExtractionResult (pageNum = slide number).
 */
@Component
@Slf4j
public class PptxDocumentHandler implements DocumentHandler {

    @Override
    public boolean supports(String filename, String mimeType) {
        if (filename != null && filename.toLowerCase().endsWith(".pptx")) return true;
        return "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                .equalsIgnoreCase(mimeType);
    }

    @Override
    public List<PageExtractionResult> extract(byte[] fileBytes) throws IOException {
        List<PageExtractionResult> results = new ArrayList<>();

        try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(fileBytes))) {
            List<XSLFSlide> slides = pptx.getSlides();

            for (int i = 0; i < slides.size(); i++) {
                XSLFSlide slide = slides.get(i);
                StringBuilder sb = new StringBuilder();

                for (XSLFShape shape : slide.getShapes()) {
                    if (shape instanceof XSLFTextShape textShape) {
                        String text = textShape.getText().strip();
                        if (!text.isEmpty()) sb.append(text).append("\n");
                    } else if (shape instanceof XSLFTable table) {
                        for (XSLFTableRow row : table.getRows()) {
                            List<String> cells = new ArrayList<>();
                            for (XSLFTableCell cell : row.getCells()) {
                                String cell_text = cell.getText().strip();
                                if (!cell_text.isEmpty()) cells.add(cell_text);
                            }
                            if (!cells.isEmpty()) sb.append(String.join(" | ", cells)).append("\n");
                        }
                    }
                }

                String slideText = sb.toString().strip();
                if (!slideText.isEmpty()) {
                    results.add(new PageExtractionResult(i + 1, slideText, "PPTX"));
                }
            }

            log.info("PPTX extracted: {} slides with text (of {} total)", results.size(), slides.size());
        }

        return results;
    }
}
