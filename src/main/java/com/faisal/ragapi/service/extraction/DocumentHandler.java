package com.faisal.ragapi.service.extraction;

import java.io.IOException;
import java.util.List;


 // Handler for a specific document type (PDF, DOCX, XLSX, etc.).
public interface DocumentHandler {

    /**
     * Returns true if this handler can process the given file.
     * Both filename and mimeType are provided because browser MIME types are unreliable —
     * file extension is the primary signal.
     */
    boolean supports(String filename, String mimeType);

    /**
     * Extract text from all pages/sections of the document.
     *
     * @param fileBytes raw file bytes
     * @return one result per logical page with non-empty text
     * @throws IOException if the document cannot be parsed at all
     */
    List<PageExtractionResult> extract(byte[] fileBytes) throws IOException;
}
