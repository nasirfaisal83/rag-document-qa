package com.faisal.ragapi.service.extraction;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

/**
 * Routes a file to the appropriate DocumentHandler based on filename / MIME type.
 *
 * Spring auto-injects all DocumentHandler beans as a List — adding a new handler
 * (e.g. DocxDocumentHandler) requires no changes here.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DocumentRouter {

    private final List<DocumentHandler> handlers;

    /**
     * Find the appropriate handler and extract text from the document.
     *
     * @param fileBytes raw file bytes
     * @param filename  original filename (primary signal for type detection)
     * @param mimeType  MIME type from the multipart request (secondary signal)
     * @return extracted pages
     * @throws IOException              if the document cannot be parsed
     * @throws IllegalArgumentException if no handler supports this file type
     */
    public List<PageExtractionResult> route(byte[] fileBytes, String filename, String mimeType)
            throws IOException {

        DocumentHandler handler = handlers.stream()
                .filter(h -> h.supports(filename, mimeType))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported file type: " + filename));

        log.info("Routing '{}' to {}", filename, handler.getClass().getSimpleName());
        return handler.extract(fileBytes);
    }
}
