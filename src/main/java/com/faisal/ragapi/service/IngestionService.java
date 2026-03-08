package com.faisal.ragapi.service;

import com.faisal.ragapi.model.Chunk;
import com.faisal.ragapi.model.Document;
import com.faisal.ragapi.model.DocumentStatus;
import com.faisal.ragapi.repository.ChunkRepository;
import com.faisal.ragapi.repository.DocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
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
    private final EmbeddingModel     embeddingModel; // Spring AI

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

        // Hold bytes before async (stream may close)
        byte[] bytes = file.getBytes();
        ingestAsync(doc.getId(), bytes);
        return doc;
    }

    /**
     * Async pipeline:
     * 1. Parse PDF → raw text per page
     * 2. Chunk text
     * 3. Embed each chunk (calls OpenAI Embeddings API)
     * 4. Persist chunks with vectors
     * 5. Mark document READY
     */
    @Async
    @Transactional
    public void ingestAsync(UUID documentId, byte[] pdfBytes) {
        try {
            // ── Step 1: Parse PDF ──────────────────────────────────────────
            List<PageText> pages = extractPages(pdfBytes);
            log.debug("Extracted {} pages from document {}", pages.size(), documentId);

            // ── Step 2: Chunk ──────────────────────────────────────────────
            List<ChunkData> chunkData = new ArrayList<>();
            int globalIndex = 0;
            for (PageText page : pages) {
                List<String> pageChunks = textChunker.chunk(page.text());
                for (String chunkText : pageChunks) {
                    chunkData.add(new ChunkData(globalIndex++, page.pageNum(), chunkText));
                }
            }
            log.debug("Created {} chunks for document {}", chunkData.size(), documentId);

            // ── Step 3+4: Embed and persist ───────────────────────────────
            List<Chunk> chunks = new ArrayList<>();
            for (ChunkData cd : chunkData) {
                float[] vector = embedText(cd.text());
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

            // ── Step 5: Mark READY ────────────────────────────────────────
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

    private List<PageText> extractPages(byte[] pdfBytes) throws IOException {
        List<PageText> pages = new ArrayList<>();
        try (PDDocument pdf = Loader.loadPDF(pdfBytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            int total = pdf.getNumberOfPages();
            for (int p = 1; p <= total; p++) {
                stripper.setStartPage(p);
                stripper.setEndPage(p);
                String text = stripper.getText(pdf).strip();
                if (!text.isEmpty()) pages.add(new PageText(p, text));
            }
        }
        return pages;
    }

    private float[] embedText(String text) {
        // Spring AI 1.0.0-M6 embed() returns float[] directly
        return embeddingModel.embed(text);
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty())
            throw new IllegalArgumentException("File must not be empty");
        String name = file.getOriginalFilename();
        if (name == null || !name.toLowerCase().endsWith(".pdf"))
            throw new IllegalArgumentException("Only PDF files are supported");
        if (file.getSize() > 50L * 1024 * 1024)
            throw new IllegalArgumentException("File exceeds maximum size of 50MB");
    }

    // ── Inner records ─────────────────────────────────────────────────────────

    private record PageText(int pageNum, String text) {}
    private record ChunkData(int index, int pageNum, String text) {}
}
