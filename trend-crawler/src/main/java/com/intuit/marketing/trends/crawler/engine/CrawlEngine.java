package com.intuit.marketing.trends.crawler.engine;

import com.intuit.marketing.trends.common.model.AuthConfig;
import com.intuit.marketing.trends.common.model.CrawlResult;

/**
 * Interface for web crawling engines.
 */
public interface CrawlEngine {

    /** Crawl a single URL without auth. */
    default CrawlResult.SubPageResult crawlPage(String url) {
        return crawlPage(url, AuthConfig.NONE);
    }

    /** Crawl a single URL with optional authentication. */
    CrawlResult.SubPageResult crawlPage(String url, AuthConfig auth);

    boolean canHandle(String url);
    int priority();
    String name();
}
