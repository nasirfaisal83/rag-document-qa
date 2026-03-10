package com.faisal.ragapi.service.extraction;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * DocumentHandler for plain-text formats: .txt, .md, .csv
 * Reads the entire file as UTF-8 text and returns it as one logical section.
 * TextChunker downstream will split it into appropriately-sized chunks.
 */
@Component
@Slf4j
public class PlainTextDocumentHandler implements DocumentHandler {

    private static final List<String> SUPPORTED_EXTENSIONS = List.of(".txt", ".md", ".csv");
    private static final List<String> SUPPORTED_MIME_TYPES = List.of(
            "text/plain", "text/markdown", "text/csv", "application/csv"
    );

    @Override
    public boolean supports(String filename, String mimeType) {
        if (filename != null) {
            String lower = filename.toLowerCase();
            if (SUPPORTED_EXTENSIONS.stream().anyMatch(lower::endsWith)) return true;
        }
        if (mimeType != null) {
            String lower = mimeType.toLowerCase();
            return SUPPORTED_MIME_TYPES.stream().anyMatch(lower::startsWith);
        }
        return false;
    }

    @Override
    public List<PageExtractionResult> extract(byte[] fileBytes) throws IOException {
        String text = new String(fileBytes, StandardCharsets.UTF_8).strip();
        if (text.isEmpty()) return List.of();

        log.info("Plain text extracted: {} chars", text.length());
        return List.of(new PageExtractionResult(1, text, "TEXT"));
    }
}
