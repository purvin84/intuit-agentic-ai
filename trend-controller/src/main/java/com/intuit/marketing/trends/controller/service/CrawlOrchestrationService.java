package com.intuit.marketing.trends.controller.service;

import com.intuit.marketing.trends.common.model.CrawlJob;
import com.intuit.marketing.trends.common.service.S3Service;
import com.intuit.marketing.trends.common.service.SqsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Orchestrates the crawl pipeline:
 * 1. Discover URLs (curated + LLM-suggested)
 * 2. Store URL list on S3
 * 3. Send SQS message to trigger Lambda AI Agent
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CrawlOrchestrationService {

    private final SourceDiscoveryService sourceDiscoveryService;
    private final S3Service s3Service;
    private final SqsService sqsService;

    @Value("${crawler.max-depth:3}")
    private int maxDepth;

    @Value("${crawler.max-urls:100}")
    private int maxUrls;

    /**
     * Execute the full crawl orchestration pipeline.
     * Triggered by EventBridge every 15 minutes.
     */
    public CrawlJob orchestrate() {
        log.info("Starting crawl orchestration");

        // Step 1: Discover URLs
        List<String> urls = sourceDiscoveryService.discoverUrls();

        if (urls.isEmpty()) {
            log.info("No URLs to crawl, skipping orchestration");
            return null;
        }

        // Step 2: Store URL list on S3
        String s3Path = s3Service.storeUrlList(urls);
        log.info("Stored {} URLs at {}", urls.size(), s3Path);

        // Step 3: Create crawl job and send to SQS
        CrawlJob crawlJob = CrawlJob.builder()
                .jobId(UUID.randomUUID().toString())
                .s3UrlListPath(s3Path)
                .urls(urls)
                .createdAt(Instant.now())
                .maxDepth(maxDepth)
                .maxUrls(maxUrls)
                .build();

        sqsService.sendCrawlJob(crawlJob);
        log.info("Sent crawl job {} to SQS with {} URLs", crawlJob.getJobId(), urls.size());

        return crawlJob;
    }
}
