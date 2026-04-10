package com.intuit.marketing.trends.crawler.strategy;

import com.intuit.marketing.trends.common.model.CrawlResult;
import com.intuit.marketing.trends.crawler.engine.CrawlEngine;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

/**
 * Retry strategy with exponential backoff and engine fallback.
 * If the primary engine fails, tries the next available engine.
 */
@Slf4j
public class RetryStrategy {

    private final Retry retry;

    public RetryStrategy(int maxAttempts) {
        RetryConfig config = RetryConfig.custom()
                .maxAttempts(maxAttempts)
                .waitDuration(Duration.ofSeconds(2))
                .retryOnResult(result -> result instanceof CrawlResult.SubPageResult spr && !spr.isSuccess())
                .build();

        this.retry = Retry.of("crawler-retry", config);
    }

    /**
     * Execute a crawl with retries and engine fallback.
     */
    public CrawlResult.SubPageResult executeWithFallback(
            String url, List<CrawlEngine> engines) {

        for (CrawlEngine engine : engines) {
            if (!engine.canHandle(url)) continue;

            try {
                Supplier<CrawlResult.SubPageResult> supplier = Retry.decorateSupplier(
                        retry, () -> engine.crawlPage(url)
                );

                CrawlResult.SubPageResult result = supplier.get();
                if (result.isSuccess()) {
                    log.debug("Successfully crawled {} using {}", url, engine.name());
                    return result;
                }

                log.warn("Engine {} failed for {}: {}, trying next engine",
                        engine.name(), url, result.getErrorMessage());

            } catch (Exception e) {
                log.warn("Engine {} threw exception for {}: {}, trying next engine",
                        engine.name(), url, e.getMessage());
            }
        }

        return CrawlResult.SubPageResult.builder()
                .url(url)
                .success(false)
                .errorMessage("All engines failed")
                .build();
    }
}
