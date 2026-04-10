package com.intuit.marketing.trends.crawler;

import com.intuit.marketing.trends.common.model.CrawlResult;
import com.intuit.marketing.trends.common.util.UrlUtils;
import com.intuit.marketing.trends.crawler.engine.HttpFetchEngine;
import com.intuit.marketing.trends.crawler.engine.SeleniumEngine;
import com.intuit.marketing.trends.crawler.strategy.AntiDetectionStrategy;
import com.intuit.marketing.trends.crawler.strategy.CrawlRateLimiter;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Main crawling tool. Ported from intuit-demo/crawler WebCrawler.
 *
 * Dual-engine architecture with IMMEDIATE fallback:
 *   1. HttpFetchEngine (fast, lightweight)
 *   2. If bot challenge / thin content / timeout → SeleniumEngine (headless Chrome)
 *   3. No pointless HTTP retries on bot challenges
 *
 * Features:
 *   - Parallel sub-URL crawling with configurable depth (default 3)
 *   - robots.txt compliance (crawler-commons)
 *   - Crawl delay respect
 *   - URL deduplication and normalization
 *   - Max pages cap per crawl
 */
@Slf4j
public class CrawlerTool {

    private final HttpFetchEngine httpEngine;
    private final SeleniumEngine seleniumEngine;
    private final AntiDetectionStrategy antiDetection;
    private final CrawlRateLimiter rateLimiter;
    private final int maxDepth;
    private final int maxPages;
    private final ExecutorService executor;

    public CrawlerTool(
            List<com.intuit.marketing.trends.crawler.engine.CrawlEngine> engines,
            AntiDetectionStrategy antiDetection,
            CrawlRateLimiter rateLimiter,
            com.intuit.marketing.trends.crawler.strategy.RetryStrategy retryStrategy,
            int maxDepth,
            int maxPages,
            int parallelism) {

        // Extract typed engines from the list
        HttpFetchEngine http = null;
        SeleniumEngine selenium = null;
        for (var engine : engines) {
            if (engine instanceof HttpFetchEngine h) http = h;
            if (engine instanceof SeleniumEngine s) selenium = s;
        }
        this.httpEngine = http;
        this.seleniumEngine = selenium;
        this.antiDetection = antiDetection;
        this.rateLimiter = rateLimiter;
        this.maxDepth = maxDepth;
        this.maxPages = maxPages;
        this.executor = Executors.newFixedThreadPool(parallelism, r -> {
            Thread t = new Thread(r, "crawler-worker");
            t.setDaemon(true);
            return t;
        });
    }

    public CrawlResult crawl(String url) {
        return crawl(url, com.intuit.marketing.trends.common.model.AuthConfig.NONE);
    }

    public CrawlResult crawl(String url, com.intuit.marketing.trends.common.model.AuthConfig auth) {
        log.info("Starting crawl: {} (maxDepth={}, maxPages={})", url, maxDepth, maxPages);
        antiDetection.resetVisited();
        long startTime = System.currentTimeMillis();

        String normalizedUrl = UrlUtils.normalize(url);
        if (!UrlUtils.isValidCrawlUrl(normalizedUrl)) {
            return errorResult(url, "Invalid URL");
        }

        // Skip robots.txt for authenticated API sources — the owner explicitly
        // configured access via auth tokens, so robots.txt doesn't apply.
        if (!auth.requiresAuth() && !antiDetection.isAllowedByRobots(normalizedUrl)) {
            return errorResult(url, "Blocked by robots.txt");
        }

        AtomicInteger pageCount = new AtomicInteger(0);
        List<CrawlResult.SubPageResult> allPages = new CopyOnWriteArrayList<>();

        // BFS crawl with depth tracking
        Queue<CrawlTask> queue = new ConcurrentLinkedQueue<>();
        queue.add(new CrawlTask(normalizedUrl, 0));
        antiDetection.isAlreadyVisited(normalizedUrl);

        while (!queue.isEmpty() && pageCount.get() < maxPages) {
            List<CrawlTask> batch = new ArrayList<>();
            while (!queue.isEmpty() && batch.size() < maxPages - pageCount.get()) {
                batch.add(queue.poll());
            }

            List<Future<CrawlResult.SubPageResult>> futures = new ArrayList<>();
            for (CrawlTask task : batch) {
                futures.add(executor.submit(() -> fetchAndProcess(task.url, auth)));
            }

            for (int i = 0; i < futures.size(); i++) {
                try {
                    CrawlResult.SubPageResult result = futures.get(i).get(90, TimeUnit.SECONDS);
                    pageCount.incrementAndGet();
                    allPages.add(result);

                    // Discover sub-links for next depth level
                    if (result.isSuccess() && result.getMarkdownContent() != null
                            && batch.get(i).depth < maxDepth) {
                        List<String> links = extractLinks(result.getMarkdownContent(), normalizedUrl);
                        for (String link : links) {
                            String norm = UrlUtils.normalize(link);
                            if (norm != null && UrlUtils.isValidCrawlUrl(norm)
                                    && !antiDetection.isAlreadyVisited(norm)
                                    && (auth.requiresAuth() || antiDetection.isAllowedByRobots(norm))
                                    && pageCount.get() + queue.size() < maxPages) {
                                queue.add(new CrawlTask(norm, batch.get(i).depth + 1));
                            }
                        }
                    }
                } catch (TimeoutException e) {
                    log.warn("Page crawl timed out: {}", batch.get(i).url);
                } catch (Exception e) {
                    log.warn("Page crawl failed: {}", e.getMessage());
                }
            }
        }

        // Build final result
        CrawlResult.SubPageResult mainPage = allPages.isEmpty() ? null : allPages.get(0);
        List<CrawlResult.SubPageResult> subPages = allPages.size() > 1
                ? allPages.subList(1, allPages.size()) : List.of();

        long elapsed = System.currentTimeMillis() - startTime;
        log.info("Crawl complete: {} — {} pages in {}ms", url, pageCount.get(), elapsed);

        return CrawlResult.builder()
                .sourceUrl(url)
                .markdownContent(mainPage != null && mainPage.isSuccess() ? mainPage.getMarkdownContent() : null)
                .crawledAt(Instant.now())
                .pagesCrawled(pageCount.get())
                .depth(maxDepth)
                .subPages(new ArrayList<>(subPages))
                .success(mainPage != null && mainPage.isSuccess())
                .errorMessage(mainPage != null && !mainPage.isSuccess() ? mainPage.getErrorMessage() : null)
                .build();
    }

    /**
     * Core dual-engine fetch. Ported from intuit-demo/crawler WebCrawler.fetchAndProcess().
     *
     * 1. Try HTTP fetch (fast)
     * 2. If bot challenge / auth error / timeout → IMMEDIATELY try Selenium (no HTTP retry)
     * 3. Validate result from whichever engine succeeded
     */
    private CrawlResult.SubPageResult fetchAndProcess(String url,
            com.intuit.marketing.trends.common.model.AuthConfig auth) {
        String domain = UrlUtils.extractDomain(url);
        if (domain != null) {
            rateLimiter.acquirePermission(domain);

            // Respect robots.txt crawl-delay
            long crawlDelay = antiDetection.getCrawlDelayMs(url);
            if (crawlDelay > 0) {
                try { Thread.sleep(crawlDelay); } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        // --- Engine 1: HTTP fetch (fast path) ---
        CrawlResult.SubPageResult httpResult = httpEngine.crawlPage(url, auth);

        if (httpResult.isSuccess()) {
            return httpResult;
        }

        // --- Decide: fallback to Selenium or give up ---
        String error = httpResult.getErrorMessage();
        boolean worthTryingSelenium = error != null && (
                error.contains(HttpFetchEngine.BOT_CHALLENGE_ERROR) ||
                error.contains("HTTP 401") ||
                error.contains("HTTP 403") ||
                error.contains("Thin content") ||
                error.contains("HTTP timeout") ||
                error.contains("HTTP error")
        );

        if (!worthTryingSelenium || seleniumEngine == null) {
            log.debug("HTTP failed for {} with no Selenium fallback: {}", url, error);
            return httpResult;
        }

        // --- Engine 2: Selenium (headless Chrome) ---
        log.info("Falling back to Selenium for: {} (reason: {})", url, error);
        return seleniumEngine.crawlPage(url, auth);
    }

    private List<String> extractLinks(String markdownContent, String sourceUrl) {
        List<String> links = new ArrayList<>();
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("\\[([^]]+)]\\(([^)]+)\\)");
        java.util.regex.Matcher matcher = pattern.matcher(markdownContent);

        while (matcher.find() && links.size() < maxPages) {
            String href = matcher.group(2);
            if (href.startsWith("/")) {
                try {
                    java.net.URI base = new java.net.URI(sourceUrl);
                    href = base.getScheme() + "://" + base.getHost() + href;
                } catch (Exception e) { continue; }
            }
            if (UrlUtils.isValidCrawlUrl(href) && UrlUtils.isSameDomain(href, sourceUrl)) {
                links.add(href);
            }
        }
        return links;
    }

    private CrawlResult errorResult(String url, String error) {
        return CrawlResult.builder()
                .sourceUrl(url).crawledAt(Instant.now())
                .success(false).errorMessage(error)
                .pagesCrawled(0).depth(0)
                .subPages(List.of())
                .build();
    }

    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private record CrawlTask(String url, int depth) {}
}
