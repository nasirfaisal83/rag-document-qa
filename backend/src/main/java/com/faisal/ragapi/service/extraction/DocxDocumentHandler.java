package com.faisal.ragapi.service.extraction;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * DocumentHandler for Word (.docx) files.
 * Extracts paragraphs and tables using Apache POI.
 *
 * Word documents always have a real text layer — no OCR or Vision fallback needed.
 * The entire document is treated as one logical section (pageNum=1) because Word
 * page breaks depend on font/margin settings, not fixed boundaries like PDFs.
 */
@Component
@Slf4j
public class DocxDocumentHandler implements DocumentHandler {

    @Override
    public boolean supports(String filename, String mimeType) {
        if (filename != null && filename.toLowerCase().endsWith(".docx")) return true;
        return "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                .equalsIgnoreCase(mimeType);
    }

    @Override
    public List<PageExtractionResult> extract(byte[] fileBytes) throws IOException {
        List<PageExtractionResult> results = new ArrayList<>();

        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(fileBytes))) {
            StringBuilder sb = new StringBuilder();

            // Extract paragraphs (body text, headings)
            for (XWPFParagraph para : doc.getParagraphs()) {
                String text = para.getText().strip();
                if (!text.isEmpty()) {
                    sb.append(text).append("\n");
                }
            }

            // Extract tables
            for (XWPFTable table : doc.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    List<String> cells = new ArrayList<>();
                    for (XWPFTableCell cell : row.getTableCells()) {
                        String cellText = cell.getText().strip();
                        if (!cellText.isEmpty()) cells.add(cellText);
                    }
                    if (!cells.isEmpty()) {
                        sb.append(String.join(" | ", cells)).append("\n");
                    }
                }
            }

            String fullText = sb.toString().strip();
            if (!fullText.isEmpty()) {
                results.add(new PageExtractionResult(1, fullText, "DOCX"));
                log.info("DOCX extracted: {} chars", fullText.length());
            }
        }

        return results;
    }
}
