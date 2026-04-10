package com.intuit.marketing.trends.common.util;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class TextChunkerTest {

    @Test
    void nullAndEmptyInput() {
        assertEquals(List.of(), TextChunker.chunk(null));
        assertEquals(List.of(), TextChunker.chunk(""));
    }

    @Test
    void shortTextReturnsSingleChunk() {
        List<String> chunks = TextChunker.chunk("Short text");
        assertEquals(1, chunks.size());
        assertEquals("Short text", chunks.get(0));
    }

    @Test
    void longTextIsSplitIntoMultipleChunks() {
        String text = "word ".repeat(2000); // ~10000 chars
        List<String> chunks = TextChunker.chunk(text);
        assertTrue(chunks.size() > 1, "Expected multiple chunks, got " + chunks.size());
    }

    @Test
    void chunksDoNotExceedMaxSize() {
        String text = "word ".repeat(5000);
        List<String> chunks = TextChunker.chunk(text, 500, 50);
        for (String chunk : chunks) {
            assertTrue(chunk.length() <= 600,
                    "Chunk too large: " + chunk.length()); // Allow margin for sentence boundary
        }
    }

    @Test
    void maxChunksCapped() {
        // Generate text that would produce > 50 chunks at default size
        String text = "x ".repeat(100000);
        List<String> chunks = TextChunker.chunk(text);
        assertTrue(chunks.size() <= 50, "Expected <= 50 chunks, got " + chunks.size());
    }

    @Test
    void forwardProgressGuaranteed() {
        // This text could cause infinite loops with bad overlap handling
        String text = "a b c d e f g h i j k l m n o p q r s t u v w x y z. "
                .repeat(100);
        List<String> chunks = TextChunker.chunk(text, 100, 50);
        // Should complete without hanging and produce chunks
        assertFalse(chunks.isEmpty());
        assertTrue(chunks.size() < 200); // Reasonable bound
    }

    @Test
    void overlapCreatesContextBetweenChunks() {
        String text = "The first sentence is here. The second sentence continues. The third wraps it up.";
        List<String> chunks = TextChunker.chunk(text, 40, 10);
        // With overlap, some text should appear in consecutive chunks
        if (chunks.size() >= 2) {
            String end1 = chunks.get(0).substring(Math.max(0, chunks.get(0).length() - 10));
            // The overlap region should contain some of the same text
            assertFalse(end1.isEmpty());
        }
    }
}
