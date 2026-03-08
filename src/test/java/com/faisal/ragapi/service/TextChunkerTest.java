package com.faisal.ragapi.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

class TextChunkerTest {

    private final TextChunker chunker = new TextChunker(500, 50);

    @Test
    void shortTextProducesSingleChunk() {
        List<String> chunks = chunker.chunk("Hello world. This is a test.");
        assertThat(chunks).hasSize(1);
    }

    @Test
    void emptyTextProducesNoChunks() {
        List<String> chunks = chunker.chunk("   ");
        assertThat(chunks).isEmpty();
    }

    @Test
    void longTextProducesMultipleChunks() {
        String sentence = "This is a test sentence with several words. ";
        String longText  = sentence.repeat(200); // ~200 sentences
        List<String> chunks = chunker.chunk(longText);
        assertThat(chunks).hasSizeGreaterThan(1);
        // No chunk should exceed chunk size
        chunks.forEach(c ->
                assertThat(chunker.countTokens(c)).isLessThanOrEqualTo(550));
    }

    @Test
    void overlappingChunksShareContent() {
        String sentence = "The quick brown fox jumps over the lazy dog. ";
        String longText  = sentence.repeat(100);
        List<String> chunks = chunker.chunk(longText);
        assertThat(chunks.size()).isGreaterThan(1);
        // Last words of chunk N should appear in chunk N+1
        String endOfFirst = chunks.get(0).substring(
                Math.max(0, chunks.get(0).length() - 50));
        assertThat(chunks.get(1)).contains(endOfFirst.trim().split(" ")[0]);
    }
}
