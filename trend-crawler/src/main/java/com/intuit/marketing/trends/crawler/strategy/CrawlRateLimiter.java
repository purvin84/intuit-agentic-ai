package com.intuit.marketing.trends.crawler.strategy;

import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-domain rate limiter to avoid overwhelming target servers.
 * Adapts rate based on response codes and respects Retry-After headers.
 */
@Slf4j
public class CrawlRateLimiter {

    private final Map<String, RateLimiter> domainLimiters = new ConcurrentHashMap<>();
    private final int defaultRequestsPerSecond;

    public CrawlRateLimiter(int defaultRequestsPerSecond) {
        this.defaultRequestsPerSecond = defaultRequestsPerSecond;
    }

    public void acquirePermission(String domain) {
        RateLimiter limiter = domainLimiters.computeIfAbsent(domain, this::createLimiter);
        limiter.acquirePermission();
    }

    public void backoff(String domain, int httpStatusCode) {
        if (httpStatusCode == 429 || httpStatusCode >= 500) {
            // Double the wait time for this domain
            RateLimiter currentLimiter = domainLimiters.get(domain);
            if (currentLimiter != null) {
                Duration currentPeriod = currentLimiter.getRateLimiterConfig().getLimitRefreshPeriod();
                Duration newPeriod = currentPeriod.multipliedBy(2);
                if (newPeriod.getSeconds() > 60) {
                    newPeriod = Duration.ofSeconds(60);
                }

                RateLimiterConfig newConfig = RateLimiterConfig.custom()
                        .limitForPeriod(1)
                        .limitRefreshPeriod(newPeriod)
                        .timeoutDuration(Duration.ofSeconds(30))
                        .build();

                domainLimiters.put(domain, RateLimiter.of(domain, newConfig));
                log.info("Backed off rate limit for {} to {}", domain, newPeriod);
            }
        }
    }

    public void respectRetryAfter(String domain, int retryAfterSeconds) {
        if (retryAfterSeconds > 0) {
            RateLimiterConfig config = RateLimiterConfig.custom()
                    .limitForPeriod(1)
                    .limitRefreshPeriod(Duration.ofSeconds(retryAfterSeconds))
                    .timeoutDuration(Duration.ofSeconds(retryAfterSeconds + 10))
                    .build();

            domainLimiters.put(domain, RateLimiter.of(domain, config));
            log.info("Respecting Retry-After: {} seconds for {}", retryAfterSeconds, domain);
        }
    }

    private RateLimiter createLimiter(String domain) {
        RateLimiterConfig config = RateLimiterConfig.custom()
                .limitForPeriod(defaultRequestsPerSecond)
                .limitRefreshPeriod(Duration.ofSeconds(1))
                .timeoutDuration(Duration.ofSeconds(30))
                .build();

        return RateLimiter.of(domain, config);
    }
}
