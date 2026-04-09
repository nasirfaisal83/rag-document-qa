package com.faisal.ragapi.service;

import com.faisal.ragapi.model.ScoredChunk;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Builds the final prompt sent to the LLM.
 * Separating this logic makes it easy to iterate on prompt design.
 */
@Component
public class PromptBuilder {

    private static final String SYSTEM_PROMPT = """
            You are a precise and helpful document analyst.

            RULES — follow these exactly:
            1. Answer using ONLY the provided context chunks below.
            2. Context may include code, configuration files, and technical content — treat all of it as valid source material.
            3. Infer answers from code snippets and config when the information is clearly implied (e.g. a database name in config, a class in code).
            4. If the context contains genuinely no relevant information, respond with exactly:
               "The document does not contain information about this topic."
            5. Cite sources inline using [Chunk N] notation after each claim.
            6. Be concise and factual. Do not speculate beyond what the context implies.
            """;

    /**
     * Assemble the full prompt with system instructions, context, and question.
     *
     * @param question the user's natural language question
     * @param chunks   retrieved chunks (ordered by similarity desc)
     * @return full prompt string for the ChatModel
     */
    /** Returns a Prompt with proper SystemMessage + UserMessage separation. */
    public Prompt buildPrompt(String question, List<ScoredChunk> chunks) {
        String userContent = "─── CONTEXT CHUNKS ───\n" + buildContext(chunks)
                + "\n─── USER QUESTION ───\n" + question;
        return new Prompt(List.of(new SystemMessage(SYSTEM_PROMPT), new UserMessage(userContent)));
    }

    /** Used by tests — returns the full prompt as a plain string. */
    public String build(String question, List<ScoredChunk> chunks) {
        return SYSTEM_PROMPT + "\n─── CONTEXT CHUNKS ───\n" + buildContext(chunks)
                + "\n─── USER QUESTION ───\n" + question;
    }

    private String buildContext(List<ScoredChunk> chunks) {
        StringBuilder context = new StringBuilder();
        for (ScoredChunk chunk : chunks) {
            String header = chunk.documentName() != null
                    ? String.format("[Chunk %d | Page %d | Document: %s | Similarity: %.2f]",
                            chunk.chunkIndex(), chunk.pageNumber(),
                            chunk.documentName(), chunk.similarity())
                    : String.format("[Chunk %d | Page %d | Similarity: %.2f]",
                            chunk.chunkIndex(), chunk.pageNumber(), chunk.similarity());
            context.append(header).append("\n").append(chunk.chunkText()).append("\n\n");
        }
        return context.toString();
    }
}
