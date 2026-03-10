package com.faisal.ragapi.service;

import com.faisal.ragapi.model.Chunk;
import com.faisal.ragapi.model.Document;
import com.faisal.ragapi.model.DocumentStatus;
import com.faisal.ragapi.repository.ChunkRepository;
import com.faisal.ragapi.repository.DocumentRepository;
import com.faisal.ragapi.service.extraction.DocumentRouter;
import com.faisal.ragapi.service.extraction.PageExtractionResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;


@Service
@RequiredArgsConstructor
@Slf4j
public class IngestionService {

    private final DocumentRepository documentRepository;
    private final ChunkRepository    chunkRepository;
    private final TextChunker        textChunker;
    private final EmbeddingModel     embeddingModel;
    private final DocumentRouter     documentRouter;

    /**
     * Entry point: save document record, then process async.
     * Returns immediately with the document (status = PROCESSING).
     */
    @Transactional
    public Document uploadDocument(MultipartFile file) throws IOException {
        validateFile(file);

        Document doc = Document.builder()
                .originalName(file.getOriginalFilename())
                .filename(UUID.randomUUID() + "_" + file.getOriginalFilename())
                .fileSize(file.getSize())
                .status(DocumentStatus.PROCESSING)
                .build();

        doc = documentRepository.save(doc);
        log.info("Saved document record {}, starting async ingestion", doc.getId());

        // Hold bytes before async — the multipart stream closes when this method returns
        byte[] bytes    = file.getBytes();
        String filename = file.getOriginalFilename();
        String mimeType = file.getContentType();
        ingestAsync(doc.getId(), bytes, filename, mimeType);
        return doc;
    }

    /**
     * Async pipeline:
     * 1. Route file to appropriate handler → per-page waterfall (PDFBox → Tesseract → Vision)
     * 2. Chunk text
     * 3. Embed each chunk (calls OpenAI Embeddings API)
     * 4. Persist chunks with vectors
     * 5. Mark document READY
     */
    @Async
    @Transactional
    public void ingestAsync(UUID documentId, byte[] fileBytes, String filename, String mimeType) {
        try {
            // ── Step 1: Extract pages via strategy waterfall ──────────────────
            List<PageExtractionResult> pages = documentRouter.route(fileBytes, filename, mimeType);
            log.debug("Extracted {} pages from document {}", pages.size(), documentId);

            // ── Step 2: Chunk ─────────────────────────────────────────────────
            List<ChunkData> chunkData = new ArrayList<>();
            int globalIndex = 0;
            for (PageExtractionResult page : pages) {
                List<String> pageChunks = textChunker.chunk(page.text());
                for (String chunkText : pageChunks) {
                    chunkData.add(new ChunkData(globalIndex++, page.pageNum(), chunkText));
                }
            }
            log.debug("Created {} chunks for document {}", chunkData.size(), documentId);

            // ── Step 3+4: Embed and persist ───────────────────────────────────
            List<Chunk> chunks = new ArrayList<>();
            for (ChunkData cd : chunkData) {
                float[] vector = embeddingModel.embed(cd.text());
                chunks.add(Chunk.builder()
                        .documentId(documentId)
                        .chunkIndex(cd.index())
                        .pageNumber(cd.pageNum())
                        .chunkText(cd.text())
                        .tokenCount(textChunker.countTokens(cd.text()))
                        .embedding(vector)
                        .build());
            }

            chunkRepository.saveAll(chunks);

            // ── Step 5: Mark READY ────────────────────────────────────────────
            documentRepository.findById(documentId).ifPresent(doc -> {
                doc.setTotalChunks(chunks.size());
                doc.setStatus(DocumentStatus.READY);
                documentRepository.save(doc);
            });

            log.info("Document {} ingested successfully ({} chunks)", documentId, chunks.size());

        } catch (Exception e) {
            log.error("Ingestion failed for document {}: {}", documentId, e.getMessage(), e);
            documentRepository.findById(documentId).ifPresent(doc -> {
                doc.setStatus(DocumentStatus.FAILED);
                doc.setErrorMessage(e.getMessage());
                documentRepository.save(doc);
            });
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void validateFile(MultipartFile file) {
    if (file == null || file.isEmpty())
        throw new IllegalArgumentException("File must not be empty");
    String name = file.getOriginalFilename();
    if (name == null || (!name.toLowerCase().endsWith(".pdf")
                      && !name.toLowerCase().endsWith(".docx")
                      && !name.toLowerCase().endsWith(".pptx")
                      && !name.toLowerCase().endsWith(".xlsx")
                      && !name.toLowerCase().endsWith(".txt")
                      && !name.toLowerCase().endsWith(".md")
                      && !name.toLowerCase().endsWith(".csv")
                      && !name.toLowerCase().endsWith(".jpg")
                      && !name.toLowerCase().endsWith(".jpeg")
                      && !name.toLowerCase().endsWith(".png")
                      && !name.toLowerCase().endsWith(".gif")
                      && !name.toLowerCase().endsWith(".bmp")
                      && !name.toLowerCase().endsWith(".tiff")
                      && !name.toLowerCase().endsWith(".tif")
                      && !name.toLowerCase().endsWith(".webp")))
        throw new IllegalArgumentException("Supported formats: PDF, DOCX, PPTX, XLSX, TXT, MD, CSV, JPG, PNG, GIF, BMP, TIFF, WEBP");
    if (file.getSize() > 50L * 1024 * 1024)
        throw new IllegalArgumentException("File exceeds maximum size of 50MB");
    }

    private record ChunkData(int index, int pageNum, String text) {}
}
