package com.faisal.ragapi.service;

import com.faisal.ragapi.model.Document;
import com.faisal.ragapi.model.DocumentStatus;
import com.faisal.ragapi.model.ScoredChunk;
import com.faisal.ragapi.repository.ChunkRepository;
import com.faisal.ragapi.repository.DocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class RAGService {

    private final DocumentRepository documentRepository;
    private final ChunkRepository    chunkRepository;
    private final EmbeddingModel     embeddingModel;
    private final ChatModel          chatModel;
    private final PromptBuilder      promptBuilder;

    @Value("${rag.retrieval.top-k:5}")            private int    topK;
    @Value("${rag.retrieval.min-similarity:0.70}") private double minSimilarity;

    /**
     * Full RAG pipeline:
     * 1. Validate document is READY
     * 2. Embed the question
     * 3. Retrieve top-K similar chunks
     * 4. Build grounding prompt
     * 5. Call LLM
     * 6. Return structured result
     */
    public QueryResult query(UUID documentId, String question) {
        // 1. Validate document
        Document doc = documentRepository.findById(documentId)
                .orElseThrow(() -> new NoSuchElementException(
                        "Document not found: " + documentId));

        if (doc.getStatus() != DocumentStatus.READY)
            throw new IllegalStateException(
                    "Document is not ready for querying. Current status: " + doc.getStatus());

        // 2. Embed the question
        float[]  questionVector = embed(question);
        String   vectorString   = toVectorString(questionVector);

        // 3. Retrieve similar chunks
        List<ScoredChunk> chunks = retrieveChunks(documentId, vectorString);

        if (chunks.isEmpty()) {
            return new QueryResult(
                    "The document does not contain information about this topic.",
                    List.of(), 0.0, question);
        }

        // 4. Build prompt
        Prompt prompt = promptBuilder.buildPrompt(question, chunks);
        log.debug("Calling LLM with {} chunks in context", chunks.size());

        // 5. Call LLM
        String answer = chatModel.call(prompt)
                .getResult().getOutput().getText();

        // 6. Compute average similarity as confidence proxy
        double confidence = chunks.stream()
                .mapToDouble(ScoredChunk::similarity).average().orElse(0.0);

        return new QueryResult(answer, chunks, confidence, question);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private List<ScoredChunk> retrieveChunks(UUID docId, String vectorString) {
        List<Object[]> rows = chunkRepository.findSimilarChunks(
                docId, vectorString, topK, minSimilarity);

        return rows.stream().map(row -> new ScoredChunk(
                ((Number) row[2]).intValue(),    // chunk_index
                ((Number) row[3]).intValue(),    // page_number
                (String)  row[4],                // chunk_text
                ((Number) row[8]).doubleValue()  // similarity score
        )).toList();
    }

    private float[] embed(String text) {
        return embeddingModel.embed(text);
    }

    /** Convert float[] to PgVector wire format "[f1,f2,...]" */
    private String toVectorString(float[] v) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(String.format("%.8f", v[i]));
        }
        return sb.append("]").toString();
    }

    // ── Result record ─────────────────────────────────────────────────────────

    public record QueryResult(
            String            answer,
            List<ScoredChunk> sources,
            double            confidence,
            String            question) {}
}
