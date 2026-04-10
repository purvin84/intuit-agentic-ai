package com.intuit.marketing.trends.common.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;

import java.time.Instant;

/**
 * DynamoDB record for content deduplication via MinHash.
 * Stores the MinHash signature of crawled content so subsequent crawls
 * of the same (or near-identical) content can be detected and skipped.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@DynamoDbBean
public class CrawlDedup {

    private static final long TTL_DAYS = 7;

    private String contentHash;
    private String sourceUrl;
    private int contentLength;
    private Instant firstSeenAt;
    private Instant lastSeenAt;
    private String s3Path;
    private long ttl;  // DynamoDB TTL — epoch seconds, auto-deleted after expiry

    @DynamoDbPartitionKey
    @DynamoDbAttribute("contentHash")
    public String getContentHash() {
        return contentHash;
    }

    @DynamoDbAttribute("sourceUrl")
    public String getSourceUrl() {
        return sourceUrl;
    }

    @DynamoDbAttribute("contentLength")
    public int getContentLength() {
        return contentLength;
    }

    @DynamoDbAttribute("firstSeenAt")
    public Instant getFirstSeenAt() {
        return firstSeenAt;
    }

    @DynamoDbAttribute("lastSeenAt")
    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    @DynamoDbAttribute("s3Path")
    public String getS3Path() {
        return s3Path;
    }

    @DynamoDbAttribute("ttl")
    public long getTtl() {
        return ttl;
    }

    /** Compute TTL as 7 days from now (epoch seconds). */
    public static long computeTtl() {
        return Instant.now().plusSeconds(TTL_DAYS * 24 * 3600).getEpochSecond();
    }
}
