package com.intuit.marketing.trends.controller.api;

import com.intuit.marketing.trends.common.model.CrawlJob;
import com.intuit.marketing.trends.controller.service.CrawlOrchestrationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * REST endpoint triggered by AWS EventBridge every 15 minutes.
 * Orchestrates the crawl pipeline: URL discovery -> S3 storage -> SQS trigger.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/crawl")
@RequiredArgsConstructor
public class CrawlOrchestrationController {

    private final CrawlOrchestrationService orchestrationService;

    /**
     * Triggered by EventBridge schedule.
     * POST /api/v1/crawl/orchestrate
     */
    @PostMapping("/orchestrate")
    public ResponseEntity<?> orchestrate() {
        log.info("Received crawl orchestration trigger");

        try {
            CrawlJob job = orchestrationService.orchestrate();

            if (job == null) {
                return ResponseEntity.ok(Map.of(
                        "status", "skipped",
                        "message", "No URLs eligible for crawling"
                ));
            }

            return ResponseEntity.ok(Map.of(
                    "status", "success",
                    "jobId", job.getJobId(),
                    "urlCount", job.getUrls().size(),
                    "s3Path", job.getS3UrlListPath()
            ));

        } catch (Exception e) {
            log.error("Crawl orchestration failed", e);
            return ResponseEntity.internalServerError().body(Map.of(
                    "status", "error",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * Manual trigger for testing.
     * POST /api/v1/crawl/trigger
     */
    @PostMapping("/trigger")
    public ResponseEntity<?> manualTrigger() {
        log.info("Manual crawl trigger received");
        return orchestrate();
    }
}
