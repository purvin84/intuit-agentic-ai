package com.intuit.marketing.trends.crawler.strategy;

import crawlercommons.robots.SimpleRobotRules;
import crawlercommons.robots.SimpleRobotRulesParser;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Anti-detection strategy with robots.txt compliance (via crawler-commons),
 * honeypot detection, and URL deduplication.
 */
@Slf4j
public class AntiDetectionStrategy {

    private static final String USER_AGENT = "TrendIntelBot/1.0 (+https://intuit.com/trends)";

    private final Map<String, SimpleRobotRules> robotsCache = new ConcurrentHashMap<>();
    private final Set<String> visitedUrls = ConcurrentHashMap.newKeySet();
    private final SimpleRobotRulesParser robotsParser = new SimpleRobotRulesParser();
    private final HttpClient httpClient;

    public AntiDetectionStrategy() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public boolean isAllowedByRobots(String url) {
        try {
            URI uri = new URI(url);
            String domain = uri.getScheme() + "://" + uri.getHost();
            SimpleRobotRules rules = robotsCache.computeIfAbsent(domain, this::fetchRobotRules);
            return rules.isAllowed(url);
        } catch (Exception e) {
            log.debug("Error checking robots.txt for {}: {}", url, e.getMessage());
            return true;
        }
    }

    public long getHumanLikeDelay() {
        return 2000 + (long) (Math.random() * 3000);
    }

    public long getCrawlDelayMs(String url) {
        try {
            URI uri = new URI(url);
            String domain = uri.getScheme() + "://" + uri.getHost();
            SimpleRobotRules rules = robotsCache.computeIfAbsent(domain, this::fetchRobotRules);
            long delay = rules.getCrawlDelay();
            return delay > 0 ? delay * 1000 : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    public boolean isHoneypot(String url, String linkCssDisplay, String linkCssVisibility) {
        if ("none".equalsIgnoreCase(linkCssDisplay) ||
                "hidden".equalsIgnoreCase(linkCssVisibility)) return true;

        String urlLower = url.toLowerCase();
        return urlLower.contains("trap") || urlLower.contains("honeypot") ||
                urlLower.contains("captcha") || urlLower.contains("bot-check");
    }

    public boolean isAlreadyVisited(String normalizedUrl) {
        return !visitedUrls.add(normalizedUrl);
    }

    public void resetVisited() {
        visitedUrls.clear();
    }

    private SimpleRobotRules fetchRobotRules(String domain) {
        try {
            String robotsUrl = domain + "/robots.txt";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(robotsUrl))
                    .header("User-Agent", USER_AGENT)
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build();

            HttpResponse<byte[]> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofByteArray());

            if (response.statusCode() == 200) {
                return robotsParser.parseContent(
                        robotsUrl, response.body(), "text/plain", USER_AGENT);
            }
        } catch (Exception e) {
            log.debug("Could not fetch robots.txt for {}: {}", domain, e.getMessage());
        }

        // Permissive default: allow everything
        return new SimpleRobotRules(SimpleRobotRules.RobotRulesMode.ALLOW_ALL);
    }
}
