package com.faisal.ragapi.controller;

import com.faisal.ragapi.dto.DocumentResponse;
import com.faisal.ragapi.model.Document;
import com.faisal.ragapi.repository.DocumentRepository;
import com.faisal.ragapi.service.IngestionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
@Tag(name = "Documents", description = "Upload and manage PDF documents")
public class DocumentController {

    private final IngestionService   ingestionService;
    private final DocumentRepository documentRepository;

    /** POST /api/documents/upload — Upload a PDF */
    @PostMapping(value = "/upload", consumes = "multipart/form-data")
    @Operation(summary = "Upload a PDF document for indexing")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ResponseEntity<DocumentResponse> upload(
            @RequestParam("file") MultipartFile file) throws IOException {
        Document doc = ingestionService.uploadDocument(file);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(DocumentResponse.from(doc));
    }

    /** GET /api/documents — List all documents */
    @GetMapping
    @Operation(summary = "List all uploaded documents")
    public List<DocumentResponse> listAll() {
        return documentRepository.findAllByOrderByCreatedAtDesc()
                .stream().map(DocumentResponse::from).toList();
    }

    /** GET /api/documents/{id} — Get document by ID */
    @GetMapping("/{id}")
    @Operation(summary = "Get document details and ingestion status")
    public ResponseEntity<DocumentResponse> getById(@PathVariable UUID id) {
        return documentRepository.findById(id)
                .map(doc -> ResponseEntity.ok(DocumentResponse.from(doc)))
                .orElse(ResponseEntity.notFound().build());
    }

    /** DELETE /api/documents/{id} — Delete document + all its chunks */
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a document and all its chunks")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        if (!documentRepository.existsById(id))
            return ResponseEntity.notFound().build();
        documentRepository.deleteById(id); // CASCADE deletes chunks
        return ResponseEntity.noContent().build();
    }

    /** DELETE /api/documents — Delete all documents and their chunks */
    @DeleteMapping
    @Operation(summary = "Delete all documents and their chunks")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public ResponseEntity<Void> deleteAll() {
        documentRepository.deleteAll(); // CASCADE deletes all chunks
        return ResponseEntity.noContent().build();
    }
}
