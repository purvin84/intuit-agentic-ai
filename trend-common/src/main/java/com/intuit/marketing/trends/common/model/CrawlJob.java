package com.intuit.marketing.trends.common.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * Represents a crawl job message passed via SQS to trigger the Lambda AI Agent.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CrawlJob {

    private String jobId;
    private String s3UrlListPath;
    private List<String> urls;
    private Instant createdAt;
    private int maxDepth;
    private int maxUrls;
}
