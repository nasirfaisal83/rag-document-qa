package com.faisal.ragapi.controller;

import com.faisal.ragapi.dto.QueryRequest;
import com.faisal.ragapi.dto.QueryResponse;
import com.faisal.ragapi.service.RAGService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.UUID;

@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
@Tag(name = "Query", description = "Query documents using natural language")
public class QueryController {

    private final RAGService   ragService;
    private final ObjectMapper objectMapper;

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

    @PostMapping(value = "/{documentId}/query/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Stream an answer about a document via SSE")
    public Flux<ServerSentEvent<String>> queryStream(
            @PathVariable UUID documentId,
            @Valid @RequestBody QueryRequest request) throws JsonProcessingException {
        RAGService.StreamQueryResult result = ragService.queryStream(documentId, request.question());

        Flux<ServerSentEvent<String>> tokenEvents = result.tokens()
                .map(token -> ServerSentEvent.<String>builder().event("token").data(token).build());

        String sourcesJson = objectMapper.writeValueAsString(
                new SourcesPayload(result.sources(), result.confidence()));
        Flux<ServerSentEvent<String>> sourcesEvent = Flux.just(
                ServerSentEvent.<String>builder().event("sources").data(sourcesJson).build());

        return tokenEvents.concatWith(sourcesEvent);
    }

    @PostMapping("/query")
    @Operation(summary = "Ask a question across all documents")
    public QueryResponse queryAll(
            @Valid @RequestBody QueryRequest request) {
        RAGService.QueryResult result = ragService.queryAllDocuments(request.question());
        return QueryResponse.from(result);
    }

    @PostMapping(value = "/query/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Stream an answer across all documents via SSE")
    public Flux<ServerSentEvent<String>> queryAllStream(
            @Valid @RequestBody QueryRequest request) throws JsonProcessingException {
        RAGService.StreamQueryResult result = ragService.queryAllDocumentsStream(request.question());

        Flux<ServerSentEvent<String>> tokenEvents = result.tokens()
                .map(token -> ServerSentEvent.<String>builder().event("token").data(token).build());

        String sourcesJson = objectMapper.writeValueAsString(
                new SourcesPayload(result.sources(), result.confidence()));
        Flux<ServerSentEvent<String>> sourcesEvent = Flux.just(
                ServerSentEvent.<String>builder().event("sources").data(sourcesJson).build());

        return tokenEvents.concatWith(sourcesEvent);
    }

    private record SourcesPayload(
            java.util.List<QueryResponse.SourceChunk> sources,
            double confidence) {}
}
