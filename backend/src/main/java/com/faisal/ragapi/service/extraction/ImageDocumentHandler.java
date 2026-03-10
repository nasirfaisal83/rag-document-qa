package com.faisal.ragapi.service.extraction;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.Media;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Set;

/**
 * DocumentHandler for image files (JPG, PNG, GIF, BMP, TIFF, WEBP).
 *
 * Uses GPT-4o-mini Vision with a describe-the-image prompt.
 * Tesseract is intentionally skipped — it produces garbled output on diagrams
 * and icon-mixed layouts, which causes the LLM to fail to answer questions.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ImageDocumentHandler implements DocumentHandler {

    private static final Set<String> EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".gif", ".bmp", ".tiff", ".tif", ".webp"
    );
    private static final Set<String> MIME_PREFIXES = Set.of(
            "image/jpeg", "image/png", "image/gif", "image/bmp",
            "image/tiff", "image/webp", "image/x-bmp"
    );

    private static final String IMAGE_DESCRIPTION_PROMPT = """
            You are analyzing an image that a user has uploaded for a Q&A system.
            Provide a comprehensive description covering:
            1. The main subject and overall purpose of the image.
            2. All visible text (labels, headings, captions, annotations).
            3. If it contains a diagram or flowchart: describe every element and the relationships/arrows between them in plain prose.
            4. If it contains a chart or graph: describe the axes, data, and key trends.
            5. Any other details a reader would need to answer questions about this image.
            Write in clear, flowing paragraphs. Do not add preamble or commentary — output only the description.
            """;

    private final ChatModel chatModel;

    @Override
    public boolean supports(String filename, String mimeType) {
        if (filename != null) {
            String lower = filename.toLowerCase();
            if (EXTENSIONS.stream().anyMatch(lower::endsWith)) return true;
        }
        if (mimeType != null) {
            String lower = mimeType.toLowerCase();
            return MIME_PREFIXES.stream().anyMatch(lower::startsWith);
        }
        return false;
    }

    @Override
    public List<PageExtractionResult> extract(byte[] fileBytes) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(fileBytes));
        if (image == null) {
            throw new IOException("Could not decode image — format may be unsupported");
        }

        // Always use Vision for images — Tesseract struggles with diagrams, icons, and
        // mixed layouts, producing garbled text that confuses the LLM.
        // Vision describes the full image content reliably regardless of type.

        // GPT-4o-mini Vision with image-description prompt
        try {
            byte[] pngBytes = toPng(image);
            Media imageMedia = Media.builder()
                    .mimeType(MimeTypeUtils.IMAGE_PNG)
                    .data(pngBytes)
                    .build();

            UserMessage userMessage = new UserMessage(IMAGE_DESCRIPTION_PROMPT, List.of(imageMedia));
            OpenAiChatOptions options = OpenAiChatOptions.builder()
                    .model("gpt-4o-mini")
                    .temperature(0.0)
                    .maxTokens(2000)
                    .build();

            String text = chatModel.call(new Prompt(List.of(userMessage), options))
                    .getResult().getOutput().getText().strip();

            if (!text.isEmpty()) {
                log.info("Image described via VISION: {} chars", text.length());
                return List.of(new PageExtractionResult(1, text, "VISION"));
            }
        } catch (Exception e) {
            log.warn("Vision description failed for image: {}", e.getMessage());
        }

        log.warn("Image extraction produced no usable text");
        return List.of();
    }

    private byte[] toPng(BufferedImage image) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "PNG", baos);
        return baos.toByteArray();
    }
}
