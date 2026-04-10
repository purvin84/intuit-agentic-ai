package com.intuit.marketing.trends.common.repository;

import com.intuit.marketing.trends.common.model.CrawlDedup;
import com.intuit.marketing.trends.common.util.MinHashUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.ScanEnhancedRequest;

import java.time.Instant;
import java.util.Optional;

/**
 * Repository for crawl content deduplication records.
 * Uses MinHash signatures as the partition key for O(1) exact-match lookup.
 * For near-duplicate detection, scans recent entries for the same source URL
 * and compares MinHash signatures for similarity.
 */
@Slf4j
@Repository
public class CrawlDedupRepository {

    private final DynamoDbTable<CrawlDedup> dedupTable;

    public CrawlDedupRepository(DynamoDbEnhancedClient enhancedClient,
                                @Value("${dynamodb.table.dedup:CrawlContentDedup}") String tableName) {
        this.dedupTable = enhancedClient.table(tableName, TableSchema.fromBean(CrawlDedup.class));
    }

    /**
     * Check if content with this exact MinHash signature was seen before.
     */
    public Optional<CrawlDedup> findByHash(String contentHash) {
        Key key = Key.builder().partitionValue(contentHash).build();
        CrawlDedup result = dedupTable.getItem(key);
        return Optional.ofNullable(result);
    }

    /**
     * Check if a near-duplicate exists for the given source URL.
     * Scans entries for the same URL and compares MinHash similarity.
     * Returns the matching entry if similarity >= threshold.
     */
    public Optional<CrawlDedup> findNearDuplicate(String sourceUrl, String newSignature) {
        // First: exact match (fast, O(1))
        Optional<CrawlDedup> exact = findByHash(newSignature);
        if (exact.isPresent()) {
            log.info("Exact content match for {} (hash: {}...)", sourceUrl,
                    newSignature.substring(0, 16));
            return exact;
        }

        // Second: scan with limit for same source URL, compare signatures.
        // Uses a capped scan to avoid full table reads in production.
        try {
            var pages = dedupTable.scan(ScanEnhancedRequest.builder()
                    .limit(500)
                    .build()).items();
            int checked = 0;
            for (CrawlDedup entry : pages) {
                if (checked++ > 500) break;
                if (sourceUrl.equals(entry.getSourceUrl())) {
                    double similarity = MinHashUtil.estimateSimilarity(
                            newSignature, entry.getContentHash());
                    if (similarity >= MinHashUtil.getThreshold()) {
                        log.info("Near-duplicate for {} (similarity: {}, hash: {}...)",
                                sourceUrl, String.format("%.2f", similarity),
                                entry.getContentHash().substring(0, 16));
                        return Optional.of(entry);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Error scanning for near-duplicates: {}", e.getMessage());
        }

        return Optional.empty();
    }

    /**
     * Save a new dedup record.
     */
    public void save(CrawlDedup dedup) {
        dedupTable.putItem(dedup);
        log.info("Stored dedup record for {} (hash: {}...)",
                dedup.getSourceUrl(), dedup.getContentHash().substring(0, 16));
    }

    /**
     * Update the lastSeenAt timestamp for an existing record.
     */
    public void updateLastSeen(String contentHash) {
        findByHash(contentHash).ifPresent(entry -> {
            entry.setLastSeenAt(Instant.now());
            entry.setTtl(CrawlDedup.computeTtl()); // Refresh TTL on every re-seen
            dedupTable.updateItem(entry);
            log.debug("Updated lastSeenAt + TTL for hash: {}...", contentHash.substring(0, 16));
        });
    }
}
