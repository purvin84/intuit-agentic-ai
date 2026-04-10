package com.intuit.marketing.trends.common.util;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MinHashUtilTest {

    @Test
    void identicalTextsProduceIdenticalSignatures() {
        String text = "The quick brown fox jumps over the lazy dog";
        String sig1 = MinHashUtil.computeSignature(text);
        String sig2 = MinHashUtil.computeSignature(text);
        assertEquals(sig1, sig2);
        assertEquals(1.0, MinHashUtil.estimateSimilarity(sig1, sig2));
    }

    @Test
    void completelyDifferentTextsHaveLowSimilarity() {
        String sig1 = MinHashUtil.computeSignature(
                "Marketing automation tools are reshaping how businesses engage customers through email");
        String sig2 = MinHashUtil.computeSignature(
                "Quantum computing advances enable faster molecular simulation for drug discovery");
        double similarity = MinHashUtil.estimateSimilarity(sig1, sig2);
        assertTrue(similarity < 0.3, "Expected < 0.3, got " + similarity);
    }

    @Test
    void nearDuplicatesDetectedAboveThreshold() {
        // Long text where only a small portion changes (simulates re-crawling a page
        // where an ad or date changed but the article is the same)
        String article = "AI powered personalization is the top marketing trend. " +
                "Brands using dynamic content see higher open rates in email campaigns. " +
                "Machine learning algorithms can now predict customer preferences with accuracy. " +
                "Segmentation strategies are evolving with real time behavioral data analysis. " +
                "Automated workflows reduce manual effort and improve campaign consistency. " +
                "Marketers report significant ROI gains from personalized subject lines. " +
                "The future of email marketing lies in predictive content optimization.";
        String base = article + " Published January 2026.";
        String variant = article + " Published February 2026.";

        String sig1 = MinHashUtil.computeSignature(base);
        String sig2 = MinHashUtil.computeSignature(variant);
        assertTrue(MinHashUtil.isDuplicate(sig1, sig2),
                "Near-duplicate not detected: similarity=" + MinHashUtil.estimateSimilarity(sig1, sig2));
    }

    @Test
    void emptyAndNullInputs() {
        assertEquals("", MinHashUtil.computeSignature(null));
        assertEquals("", MinHashUtil.computeSignature(""));
        assertEquals("", MinHashUtil.computeSignature("   "));
        assertEquals(0.0, MinHashUtil.estimateSimilarity(null, "abc"));
        assertEquals(0.0, MinHashUtil.estimateSimilarity("abc", null));
        assertEquals(0.0, MinHashUtil.estimateSimilarity("", ""));
    }

    @Test
    void signatureIsFixedLength() {
        String sig = MinHashUtil.computeSignature("Some marketing content about trends");
        // 128 hashes * 8 hex chars each = 1024 chars
        assertEquals(1024, sig.length());
    }

    @Test
    void shortTextStillProducesSignature() {
        String sig = MinHashUtil.computeSignature("hi");
        assertFalse(sig.isEmpty());
        assertEquals(1024, sig.length());
    }

    @Test
    void deterministicAcrossInvocations() {
        // Fixed seed means signatures are reproducible
        String text = "Content marketing strategies for small businesses in 2026";
        String sig = MinHashUtil.computeSignature(text);
        for (int i = 0; i < 10; i++) {
            assertEquals(sig, MinHashUtil.computeSignature(text));
        }
    }

    @Test
    void thresholdIs80Percent() {
        assertEquals(0.8, MinHashUtil.getThreshold());
    }
}
