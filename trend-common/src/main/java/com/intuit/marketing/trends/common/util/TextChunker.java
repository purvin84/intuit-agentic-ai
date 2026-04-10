package com.intuit.marketing.trends.common.util;

import java.util.ArrayList;
import java.util.List;

/**
 * Utility to split large text content into chunks suitable for embedding generation.
 * Uses a sliding window approach with overlap to maintain context across chunks.
 */
public final class TextChunker {

    private static final int DEFAULT_CHUNK_SIZE = 2000;
    private static final int DEFAULT_OVERLAP = 200;
    private static final int MAX_CHUNKS = 50;

    private TextChunker() {}

    public static List<String> chunk(String text) {
        return chunk(text, DEFAULT_CHUNK_SIZE, DEFAULT_OVERLAP);
    }

    public static List<String> chunk(String text, int chunkSize, int overlap) {
        if (text == null || text.isEmpty()) {
            return List.of();
        }

        // Cap input to avoid OOM on very large crawl results
        if (text.length() > chunkSize * MAX_CHUNKS) {
            text = text.substring(0, chunkSize * MAX_CHUNKS);
        }

        List<String> chunks = new ArrayList<>();
        int start = 0;

        while (start < text.length() && chunks.size() < MAX_CHUNKS) {
            int end = Math.min(start + chunkSize, text.length());

            // Try to break at a sentence boundary (only look in the back half of the chunk)
            if (end < text.length()) {
                int searchFrom = start + chunkSize / 2;
                int sentenceEnd = findSentenceBoundary(text, searchFrom, end);
                if (sentenceEnd > searchFrom) {
                    end = sentenceEnd;
                }
            }

            String chunk = text.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }

            // Ensure forward progress: always advance by at least (chunkSize - overlap)
            int advance = end - overlap;
            if (advance <= start) {
                advance = start + chunkSize - overlap;
            }
            start = advance;
        }

        return chunks;
    }

    private static int findSentenceBoundary(String text, int from, int to) {
        String[] sentenceEnders = {". ", ".\n", "! ", "!\n", "? ", "?\n"};
        int bestPos = -1;

        for (String ender : sentenceEnders) {
            int pos = text.lastIndexOf(ender, to);
            if (pos >= from && pos > bestPos) {
                bestPos = pos + ender.length();
            }
        }

        if (bestPos == -1) {
            int pos = text.lastIndexOf("\n\n", to);
            if (pos >= from) {
                bestPos = pos + 2;
            }
        }

        return bestPos;
    }
}
