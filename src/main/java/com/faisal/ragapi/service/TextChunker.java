package com.faisal.ragapi.service;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits raw text into overlapping token-aware chunks.
 * Uses JTokkit to count tokens the same way OpenAI counts them.
 */
@Component
public class TextChunker {

    private final Encoding encoding;
    private final int chunkSize;
    private final int chunkOverlap;

    public TextChunker(
            @Value("${rag.chunking.chunk-size:500}") int chunkSize,
            @Value("${rag.chunking.chunk-overlap:50}") int chunkOverlap) {
        this.chunkSize    = chunkSize;
        this.chunkOverlap = chunkOverlap;
        this.encoding     = Encodings.newLazyEncodingRegistry()
                                     .getEncoding(EncodingType.CL100K_BASE);
    }

    /**
     * Split text into chunks.
     * @param text full page or document text
     * @return list of chunk strings
     */
    public List<String> chunk(String text) {
        // 1. Split into sentences (simple punctuation-based split)
        String[] sentences = text.split("(?<=[.!?])\\s+");

        List<String> chunks    = new ArrayList<>();
        StringBuilder current  = new StringBuilder();
        int currentTokens      = 0;

        for (String sentence : sentences) {
            int sentenceTokens = countTokens(sentence);

            // If adding this sentence exceeds chunk size, flush current chunk
            if (currentTokens + sentenceTokens > chunkSize && currentTokens > 0) {
                chunks.add(current.toString().trim());

                // Retain overlap: keep last N tokens worth of text
                String overlap = extractOverlap(current.toString());
                current        = new StringBuilder(overlap);
                currentTokens  = countTokens(overlap);
            }

            current.append(sentence).append(" ");
            currentTokens += sentenceTokens;
        }

        // Flush remaining text
        String tail = current.toString().trim();
        if (!tail.isEmpty()) chunks.add(tail);

        return chunks;
    }

    /** Extract trailing chunkOverlap tokens from text for the next window */
    private String extractOverlap(String text) {
        String[] words   = text.split("\\s+");
        int budget       = chunkOverlap;
        int startIdx     = words.length;

        while (startIdx > 0 && budget > 0) {
            startIdx--;
            budget -= countTokens(words[startIdx]);
        }

        StringBuilder sb = new StringBuilder();
        for (int i = startIdx; i < words.length; i++)
            sb.append(words[i]).append(" ");
        return sb.toString().trim();
    }

    public int countTokens(String text) {
        return encoding.countTokens(text);
    }
}
