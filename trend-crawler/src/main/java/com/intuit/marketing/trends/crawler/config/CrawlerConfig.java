package com.intuit.marketing.trends.crawler.config;

import com.intuit.marketing.trends.crawler.CrawlerTool;
import com.intuit.marketing.trends.crawler.engine.CrawlEngine;
import com.intuit.marketing.trends.crawler.engine.HttpFetchEngine;
import com.intuit.marketing.trends.crawler.engine.SeleniumEngine;
import com.intuit.marketing.trends.crawler.sanitizer.HtmlSanitizer;
import com.intuit.marketing.trends.crawler.strategy.AntiDetectionStrategy;
import com.intuit.marketing.trends.crawler.strategy.CrawlRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Configuration
public class CrawlerConfig {

    @Value("${crawler.rate-limit.requests-per-second:2}")
    private int requestsPerSecond;

    @Value("${crawler.max-depth:3}")
    private int maxDepth;

    @Value("${crawler.max-pages:20}")
    private int maxPages;

    @Value("${crawler.parallelism:5}")
    private int parallelism;

    @Bean
    public HtmlSanitizer htmlSanitizer() {
        return new HtmlSanitizer();
    }

    @Bean
    public AntiDetectionStrategy antiDetectionStrategy() {
        return new AntiDetectionStrategy();
    }

    @Bean
    public CrawlRateLimiter crawlRateLimiter() {
        return new CrawlRateLimiter(requestsPerSecond);
    }

    @Bean
    public List<CrawlEngine> crawlEngines(HtmlSanitizer htmlSanitizer) {
        List<CrawlEngine> engines = new ArrayList<>();
        engines.add(new HttpFetchEngine(htmlSanitizer));
        engines.add(new SeleniumEngine(htmlSanitizer));
        engines.sort(Comparator.comparingInt(CrawlEngine::priority));
        return engines;
    }

    @Bean
    public CrawlerTool crawlerTool(
            List<CrawlEngine> crawlEngines,
            AntiDetectionStrategy antiDetectionStrategy,
            CrawlRateLimiter crawlRateLimiter) {
        return new CrawlerTool(
                crawlEngines, antiDetectionStrategy,
                crawlRateLimiter, null,
                maxDepth, maxPages, parallelism);
    }
}
