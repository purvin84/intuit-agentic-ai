package com.intuit.marketing.trends.agent.tool;

import com.intuit.marketing.trends.common.model.AuthConfig;
import com.intuit.marketing.trends.common.model.CrawlDedup;
import com.intuit.marketing.trends.common.model.CrawlResult;
import com.intuit.marketing.trends.common.model.Source;
import com.intuit.marketing.trends.common.repository.CrawlDedupRepository;
import com.intuit.marketing.trends.common.repository.SourceRepository;
import com.intuit.marketing.trends.common.service.S3Service;
import com.intuit.marketing.trends.common.service.SecretsService;
import com.intuit.marketing.trends.common.util.MinHashUtil;
import com.intuit.marketing.trends.crawler.CrawlerTool;
import com.intuit.marketing.trends.crawler.engine.CrawlEngine;
import com.intuit.marketing.trends.crawler.engine.HttpFetchEngine;
import com.intuit.marketing.trends.crawler.engine.SeleniumEngine;
import com.intuit.marketing.trends.crawler.sanitizer.HtmlSanitizer;
import com.intuit.marketing.trends.crawler.strategy.AntiDetectionStrategy;
import com.intuit.marketing.trends.crawler.strategy.CrawlRateLimiter;
import com.intuit.marketing.trends.crawler.strategy.RetryStrategy;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.document.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Crawl tool with auth resolution and MinHash deduplication.
 *
 * For each URL:
 * 1. Look up the Source in DDB to check for auth config
 * 2. If auth required, resolve the actual token from Secrets Manager
 * 3. Crawl with auth headers applied
 * 4. MinHash dedup check
 * 5. Store to S3 if new content
 */
@Slf4j
public class WebCrawlTool implements AgentTool {

    private final CrawlerTool crawlerTool;
    private final S3Service s3Service;
    private final CrawlDedupRepository dedupRepository;
    private final SourceRepository sourceRepository;
    private final SecretsService secretsService;

    public WebCrawlTool(S3Service s3Service, CrawlDedupRepository dedupRepository,
                        SourceRepository sourceRepository, SecretsService secretsService) {
        this.s3Service = s3Service;
        this.dedupRepository = dedupRepository;
        this.sourceRepository = sourceRepository;
        this.secretsService = secretsService;

        HtmlSanitizer sanitizer = new HtmlSanitizer();
        AntiDetectionStrategy antiDetection = new AntiDetectionStrategy();
        CrawlRateLimiter rateLimiter = new CrawlRateLimiter(2);
        RetryStrategy retryStrategy = new RetryStrategy(3);

        List<CrawlEngine> engines = new ArrayList<>();
        engines.add(new HttpFetchEngine(sanitizer));
        engines.add(new SeleniumEngine(sanitizer));
        engines.sort(Comparator.comparingInt(CrawlEngine::priority));

        int maxDepth = envInt("CRAWLER_MAX_DEPTH", 3);
        int maxPages = envInt("CRAWLER_MAX_PAGES", 20);
        int parallelism = envInt("CRAWLER_PARALLELISM", 5);

        this.crawlerTool = new CrawlerTool(
                engines, antiDetection, rateLimiter, retryStrategy,
                maxDepth, maxPages, parallelism);
    }

    @Override
    public String name() { return "crawl_website"; }

    @Override
    public String description() {
        return "Crawls a website URL with automatic authentication (if configured for this source) " +
                "and MinHash content deduplication. If content is near-identical to a previous crawl, " +
                "returns duplicate=true. Otherwise stores content to S3 and returns the s3_path.";
    }

    @Override
    public Document inputSchema() {
        return Document.mapBuilder()
                .putString("type", "object")
                .putDocument("properties", Document.mapBuilder()
                        .putDocument("url", Document.mapBuilder()
                                .putString("type", "string")
                                .putString("description", "The website URL to crawl")
                                .build())
                        .build())
                .putDocument("required", Document.listBuilder()
                        .addString("url")
                        .build())
                .build();
    }

    @Override
    public String execute(Document input) {
        String url = input.asMap().get("url").asString();
        log.info("crawl_website: crawling {}", url);

        // Resolve auth from Source config + Secrets Manager
        AuthConfig auth = resolveAuth(url);
        if (auth.requiresAuth()) {
            log.info("crawl_website: AUTH FOUND — type={}, header={}, url={}",
                    auth.getAuthType(),
                    auth.getAuthType().name().equals("CUSTOM_HEADER") ? auth.getHeaderName() : "Authorization",
                    url);
        } else {
            log.info("crawl_website: no auth configured for {}", url);
        }

        CrawlResult result = crawlerTool.crawl(url, auth);

        if (!result.isSuccess()) {
            return String.format("{\"success\":false,\"url\":\"%s\",\"error\":\"%s\"}",
                    esc(url), esc(result.getErrorMessage() != null ? result.getErrorMessage() : "unknown"));
        }

        String fullContent = result.getStitchedContent();

        // MinHash deduplication
        String signature = MinHashUtil.computeSignature(fullContent);
        if (!signature.isEmpty()) {
            Optional<CrawlDedup> existing = dedupRepository.findNearDuplicate(url, signature);
            if (existing.isPresent()) {
                CrawlDedup dup = existing.get();
                dedupRepository.updateLastSeen(dup.getContentHash());
                log.info("crawl_website: DUPLICATE for {}", url);
                return String.format(
                        "{\"success\":true,\"url\":\"%s\",\"duplicate\":true," +
                        "\"original_s3_path\":\"%s\",\"message\":\"Content near-identical to previous crawl\"}",
                        esc(url), esc(dup.getS3Path()));
            }
        }

        // Store new content
        String s3Path = s3Service.storeMarkdown(url, fullContent);

        if (!signature.isEmpty()) {
            dedupRepository.save(CrawlDedup.builder()
                    .contentHash(signature).sourceUrl(url)
                    .contentLength(fullContent.length())
                    .firstSeenAt(Instant.now()).lastSeenAt(Instant.now())
                    .s3Path(s3Path).ttl(CrawlDedup.computeTtl()).build());
        }

        String excerpt = fullContent.length() > 2000
                ? fullContent.substring(0, 2000) + "..." : fullContent;

        log.info("crawl_website: NEW — {} pages, {} chars at {}", result.getPagesCrawled(), fullContent.length(), s3Path);

        return String.format(
                "{\"success\":true,\"url\":\"%s\",\"duplicate\":false,\"pages_crawled\":%d," +
                "\"content_length\":%d,\"s3_path\":\"%s\",\"excerpt\":\"%s\"}",
                esc(url), result.getPagesCrawled(), fullContent.length(), esc(s3Path), esc(excerpt));
    }

    /**
     * Look up the Source in DDB and resolve auth token from Secrets Manager.
     *
     * Tries multiple matching strategies because the crawl URL may differ
     * from the stored endpoint (e.g. extra query params, trailing slash):
     *   1. Exact match
     *   2. URL without query parameters
     *   3. Any stored endpoint that is a prefix of the crawl URL
     *   4. Any stored endpoint on the same host+path base
     */
    private AuthConfig resolveAuth(String url) {
        try {
            // Strategy 1: Exact match
            Optional<Source> source = sourceRepository.findByEndpoint(url);
            if (source.isPresent() && source.get().requiresAuth()) {
                log.debug("Auth resolved via exact match for {}", url);
                return secretsService.resolveAuth(source.get());
            }

            // Strategy 2: Strip query params
            String baseUrl = url.contains("?") ? url.substring(0, url.indexOf('?')) : url;
            if (!baseUrl.equals(url)) {
                source = sourceRepository.findByEndpoint(baseUrl);
                if (source.isPresent() && source.get().requiresAuth()) {
                    log.debug("Auth resolved via base URL match for {}", url);
                    return secretsService.resolveAuth(source.get());
                }
            }

            // Strategy 3: Check all sources — prefix match or same host
            for (Source s : sourceRepository.findEnabled()) {
                if (!s.requiresAuth()) continue;
                String ep = s.getEndpoint();

                // Crawl URL starts with the stored endpoint
                if (url.startsWith(ep) || baseUrl.startsWith(ep)) {
                    log.debug("Auth resolved via prefix match: {} starts with {}", url, ep);
                    return secretsService.resolveAuth(s);
                }

                // Same host and path prefix (handles trailing slash, extra path segments)
                String epBase = ep.contains("?") ? ep.substring(0, ep.indexOf('?')) : ep;
                if (baseUrl.startsWith(epBase) || epBase.startsWith(baseUrl)) {
                    log.debug("Auth resolved via base prefix match: {} ~ {}", url, ep);
                    return secretsService.resolveAuth(s);
                }
            }
        } catch (Exception e) {
            log.debug("Auth lookup failed for {} (using no auth): {}", url, e.getMessage());
        }
        return AuthConfig.NONE;
    }

    public void shutdown() { crawlerTool.shutdown(); }

    private static String esc(String t) {
        return t.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "").replace("\t", " ");
    }

    private static int envInt(String k, int d) {
        String v = System.getenv(k);
        if (v != null) { try { return Integer.parseInt(v); } catch (NumberFormatException ignored) {} }
        return d;
    }
}
