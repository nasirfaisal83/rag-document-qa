package com.faisal.ragapi.service.extraction;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.Media;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Strategy 3: GPT-4o-mini Vision for pages where PDFBox and Tesseract both fail.
 * Handles complex diagrams, charts, flowcharts, and very poor-quality scans.
 * Uses gpt-4o-mini to minimize cost while still getting meaningful text from visual content.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class VisionExtractor implements PageExtractor {

    private final ChatModel chatModel;

    private static final String VISION_PROMPT = """
            You are a precise document digitizer.
            Extract ALL text visible in this document page image exactly as it appears.
            Include headings, body text, tables, captions, labels, and any other textual content.
            Preserve reading order (top-to-bottom, left-to-right).
            For tables, represent them as pipe-separated rows.
            For diagrams or images without readable text, write a concise one-sentence description in square brackets.
            Output only the extracted content — no preamble, no commentary.
            """;

    @Override
    public String extract(PDDocument doc, int pageNum, BufferedImage pageImage) {
        if (pageImage == null) return "";
        try {
            byte[] pngBytes = toPng(pageImage);

            // Media.builder().data(Object) accepts byte[] directly
            Media imageMedia = Media.builder()
                    .mimeType(MimeTypeUtils.IMAGE_PNG)
                    .data(pngBytes)
                    .build();

            UserMessage userMessage = new UserMessage(VISION_PROMPT, List.of(imageMedia));

            // Override model to gpt-4o-mini for cost control; this call only, not the global model
            OpenAiChatOptions visionOptions = OpenAiChatOptions.builder()
                    .model("gpt-4o-mini")
                    .temperature(0.0)
                    .maxTokens(2000)
                    .build();

            Prompt prompt = new Prompt(List.of(userMessage), visionOptions);

            return chatModel.call(prompt)
                    .getResult()
                    .getOutput()
                    .getText()
                    .strip();

        } catch (Exception e) {
            log.warn("Vision extraction failed on page {}: {}", pageNum, e.getMessage());
            return "";
        }
    }

    @Override
    public String strategyName() { return "VISION"; }

    private byte[] toPng(BufferedImage image) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "PNG", baos);
        return baos.toByteArray();
    }
}
