package com.faisal.ragapi.controller;

import com.faisal.ragapi.dto.QueryRequest;
import com.faisal.ragapi.dto.QueryResponse;
import com.faisal.ragapi.service.RAGService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
@Tag(name = "Query", description = "Query documents using natural language")
public class QueryController {

    private final RAGService ragService;

    /**
     * POST /api/documents/{documentId}/query
     * Body: { "question": "What are the payment terms?" }
     */
    @PostMapping("/{documentId}/query")
    @Operation(summary = "Ask a natural language question about a document")
    public QueryResponse query(
            @PathVariable UUID documentId,
            @Valid @RequestBody QueryRequest request) {
        RAGService.QueryResult result = ragService.query(documentId, request.question());
        return QueryResponse.from(result);
    }
}
