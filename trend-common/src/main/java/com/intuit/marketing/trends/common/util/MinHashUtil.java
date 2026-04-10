package com.intuit.marketing.trends.common.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * Pure Java MinHash implementation for near-duplicate content detection.
 *
 * MinHash estimates the Jaccard similarity between two documents by comparing
 * compact signatures instead of full content. This allows O(1) duplicate
 * detection via DynamoDB lookup instead of pairwise comparison.
 *
 * Algorithm:
 * 1. Shingle the text into overlapping n-word sequences
 * 2. Apply k independent hash functions to each shingle
 * 3. For each hash function, keep the minimum hash value
 * 4. The resulting k-length signature is the MinHash
 *
 * Two documents with Jaccard similarity J will have matching MinHash values
 * with probability J. With 128 hash functions, the estimate is accurate
 * to within ~9% (1/sqrt(128)).
 */
public final class MinHashUtil {

    private static final int NUM_HASHES = 128;
    private static final int SHINGLE_SIZE = 3; // 3-word shingles
    private static final double SIMILARITY_THRESHOLD = 0.8;

    // Large primes for universal hash family: h(x) = (a*x + b) mod p
    private static final long LARGE_PRIME = 4294967311L; // next prime after 2^32
    private static final long[] HASH_A;
    private static final long[] HASH_B;

    static {
        Random rng = new Random(42); // Fixed seed for reproducible signatures
        HASH_A = new long[NUM_HASHES];
        HASH_B = new long[NUM_HASHES];
        for (int i = 0; i < NUM_HASHES; i++) {
            HASH_A[i] = 1 + rng.nextLong(LARGE_PRIME - 1);
            HASH_B[i] = rng.nextLong(LARGE_PRIME);
        }
    }

    private MinHashUtil() {}

    /**
     * Compute a MinHash signature for the given text.
     * Returns a hex-encoded string of the 128 minimum hash values.
     */
    public static String computeSignature(String text) {
        if (text == null || text.isBlank()) return "";

        Set<Long> shingleHashes = shingle(text);
        if (shingleHashes.isEmpty()) return "";

        long[] signature = new long[NUM_HASHES];
        Arrays.fill(signature, Long.MAX_VALUE);

        for (long shingleHash : shingleHashes) {
            for (int i = 0; i < NUM_HASHES; i++) {
                long hash = Math.floorMod(HASH_A[i] * shingleHash + HASH_B[i], LARGE_PRIME);
                if (hash < signature[i]) {
                    signature[i] = hash;
                }
            }
        }

        // Encode as hex string for DDB storage
        StringBuilder sb = new StringBuilder(NUM_HASHES * 8);
        for (long val : signature) {
            sb.append(String.format("%08x", val & 0xFFFFFFFFL));
        }
        return sb.toString();
    }

    /**
     * Estimate Jaccard similarity between two MinHash signatures.
     * Returns a value between 0.0 (completely different) and 1.0 (identical).
     */
    public static double estimateSimilarity(String sig1, String sig2) {
        if (sig1 == null || sig2 == null || sig1.isEmpty() || sig2.isEmpty()) return 0.0;
        if (sig1.equals(sig2)) return 1.0;
        if (sig1.length() != sig2.length()) return 0.0;

        int chunkSize = 8; // Each hash is 8 hex chars
        int numHashes = sig1.length() / chunkSize;
        int matches = 0;

        for (int i = 0; i < numHashes; i++) {
            int start = i * chunkSize;
            int end = start + chunkSize;
            if (sig1.substring(start, end).equals(sig2.substring(start, end))) {
                matches++;
            }
        }

        return (double) matches / numHashes;
    }

    /**
     * Check if two signatures are similar enough to be considered duplicates.
     */
    public static boolean isDuplicate(String sig1, String sig2) {
        return estimateSimilarity(sig1, sig2) >= SIMILARITY_THRESHOLD;
    }

    /**
     * Get the similarity threshold used for duplicate detection.
     */
    public static double getThreshold() {
        return SIMILARITY_THRESHOLD;
    }

    /**
     * Create 3-word shingles from text and return their hash values.
     */
    private static Set<Long> shingle(String text) {
        // Normalize: lowercase, collapse whitespace
        String normalized = text.toLowerCase()
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();

        String[] words = normalized.split(" ");
        Set<Long> hashes = new HashSet<>();

        if (words.length < SHINGLE_SIZE) {
            hashes.add(hashString(normalized));
            return hashes;
        }

        for (int i = 0; i <= words.length - SHINGLE_SIZE; i++) {
            String shingle = words[i] + " " + words[i + 1] + " " + words[i + 2];
            hashes.add(hashString(shingle));
        }

        return hashes;
    }

    /**
     * Hash a string to a long using MD5 (first 8 bytes).
     * MD5 is fine here — we need distribution, not cryptographic security.
     */
    private static long hashString(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(s.getBytes(StandardCharsets.UTF_8));
            long hash = 0;
            for (int i = 0; i < 8; i++) {
                hash = (hash << 8) | (digest[i] & 0xFF);
            }
            return hash;
        } catch (NoSuchAlgorithmException e) {
            // MD5 is always available
            throw new RuntimeException(e);
        }
    }
}
