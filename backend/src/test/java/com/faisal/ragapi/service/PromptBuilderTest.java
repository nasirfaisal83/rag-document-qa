package com.faisal.ragapi.service;

import com.faisal.ragapi.model.ScoredChunk;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

class PromptBuilderTest {

    private final PromptBuilder builder = new PromptBuilder();

    @Test
    void promptContainsQuestion() {
        String question = "What are the payment terms?";
        String prompt   = builder.build(question, List.of());
        assertThat(prompt).contains(question);
    }

    @Test
    void promptContainsChunkText() {
        ScoredChunk chunk = new ScoredChunk(1, 2, "Payment is due in 30 days.", 0.92, null, null);
        String prompt = builder.build("question", List.of(chunk));
        assertThat(prompt).contains("Payment is due in 30 days.");
        assertThat(prompt).contains("Chunk 1");
        assertThat(prompt).contains("Page 2");
    }

    @Test
    void promptContainsGroundingInstruction() {
        String prompt = builder.build("q", List.of());
        assertThat(prompt).containsIgnoringCase("only");
        assertThat(prompt).containsIgnoringCase("context");
    }
}
