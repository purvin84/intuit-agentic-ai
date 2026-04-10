package com.intuit.marketing.trends.crawler.engine;

import com.intuit.marketing.trends.common.model.CrawlResult;
import com.intuit.marketing.trends.crawler.sanitizer.HtmlSanitizer;
import lombok.extern.slf4j.Slf4j;

import com.intuit.marketing.trends.common.model.AuthConfig;
import com.intuit.marketing.trends.common.model.AuthType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Random;
import java.util.zip.GZIPInputStream;

/**
 * Fast HTTP fetch engine. Ported from intuit-demo/crawler WebCrawler.httpFetch().
 *
 * Returns a result with a {@code botChallengeDetected} error message when WAF/CAPTCHA
 * signals are found, so the caller can immediately switch to Selenium without retrying HTTP.
 *
 * Only retries on transient errors (429 rate limit, network timeout).
 */
@Slf4j
public class HttpFetchEngine implements CrawlEngine {

    private final HtmlSanitizer htmlSanitizer;
    private final HttpClient httpClient;
    private final Random random = new Random();

    public static final String BOT_CHALLENGE_ERROR = "BOT_CHALLENGE_DETECTED";

    private static final int HTTP_TIMEOUT_SECONDS = 30;
    private static final int MAX_CONTENT_LENGTH = 5_000_000;
    private static final int MIN_CONTENT_LENGTH = 512;
    private static final int MAX_429_RETRIES = 2;

    private static final List<String> USER_AGENTS = List.of(
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_5) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_5) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Safari/605.1.15",
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    );

    private static final List<String> BOT_CHALLENGE_SIGNALS = List.of(
            "managed_checking_msg",
            "cf-browser-verification",
            "challenge-platform",
            "awsWafCookieDomainList",
            "gokuProps",
            "_cf_chl_opt",
            "Please enable JS and disable any ad blocker",
            "captcha", "recaptcha", "hcaptcha",
            "just a moment",
            "Attention Required",
            "cf-challenge",
            "cf_chl_prog",
            "Checking your browser",
            "Enable JavaScript and cookies"
    );

    public HttpFetchEngine(HtmlSanitizer htmlSanitizer) {
        this.htmlSanitizer = htmlSanitizer;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public CrawlResult.SubPageResult crawlPage(String url, AuthConfig auth) {
        for (int attempt = 0; attempt <= MAX_429_RETRIES; attempt++) {
            try {
                if (attempt > 0) {
                    long backoffMs = (long) Math.pow(2, attempt) * 1000;
                    log.info("429 retry {} for {} (backoff {}ms)", attempt, url, backoffMs);
                    Thread.sleep(backoffMs);
                }

                // Apply QUERY_PARAM auth by appending token to URL
                String requestUrl = url;
                if (auth != null && auth.requiresAuth()
                        && auth.getAuthType() == AuthType.QUERY_PARAM) {
                    String separator = requestUrl.contains("?") ? "&" : "?";
                    String paramName = auth.getQueryParamName() != null
                            ? auth.getQueryParamName() : "access_token";
                    requestUrl = requestUrl + separator + paramName + "=" + auth.getToken();
                }

                HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(requestUrl))
                        .header("User-Agent", getRandomUserAgent())
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "en-US,en;q=0.9")
                        .header("Accept-Encoding", "gzip")
                        .header("Upgrade-Insecure-Requests", "1")
                        .header("Sec-Fetch-Dest", "document")
                        .header("Sec-Fetch-Mode", "navigate")
                        .header("Sec-Fetch-Site", "none")
                        .header("Sec-Fetch-User", "?1")
                        .header("Cache-Control", "max-age=0")
                        .timeout(Duration.ofSeconds(HTTP_TIMEOUT_SECONDS))
                        .GET();

                // Apply BEARER_TOKEN or CUSTOM_HEADER auth
                if (auth != null && auth.requiresAuth()) {
                    if (auth.getAuthType() == AuthType.BEARER_TOKEN) {
                        reqBuilder.header("Authorization", "Bearer " + auth.getToken());
                    } else if (auth.getAuthType() == AuthType.CUSTOM_HEADER
                            && auth.getHeaderName() != null) {
                        reqBuilder.header(auth.getHeaderName(), auth.getToken());
                    }
                }

                HttpRequest request = reqBuilder.build();

                HttpResponse<byte[]> response = httpClient.send(request,
                        HttpResponse.BodyHandlers.ofByteArray());

                int status = response.statusCode();

                // 429 — only case where we retry HTTP
                if (status == 429) {
                    log.warn("Rate limited (429) for: {}", url);
                    continue;
                }

                // 401/403 — likely needs a real browser, signal bot challenge
                if (status == 401 || status == 403) {
                    log.info("HTTP {} for {} — needs browser", status, url);
                    return botChallenge(url, "HTTP " + status);
                }

                // Hard errors — no fallback will help
                if (status == 404) return failure(url, "HTTP 404 Not Found");
                if (status >= 500) return failure(url, "HTTP " + status + " Server Error");
                if (status != 200) return failure(url, "HTTP " + status);

                String contentType = response.headers()
                        .firstValue("Content-Type").orElse("");

                // Decode body (gzip handling)
                String body = decodeBody(response);

                if (body.length() > MAX_CONTENT_LENGTH) {
                    return failure(url, "Content too large: " + body.length());
                }

                // JSON responses (APIs like X, Meta) — bypass HTML sanitization,
                // return as a markdown code block for downstream processing
                if (contentType.contains("application/json") || isJsonBody(body)) {
                    String markdown = "# API Response: " + url + "\n\n```json\n" + body + "\n```";
                    log.info("HTTP fetch success (JSON): {} ({} chars)", url, markdown.length());
                    return CrawlResult.SubPageResult.builder()
                            .url(url).markdownContent(markdown)
                            .crawledAt(Instant.now()).success(true)
                            .build();
                }

                // Non-HTML, non-JSON content — reject
                if (!contentType.isEmpty() && !contentType.contains("text/html")
                        && !contentType.contains("application/xhtml")
                        && !contentType.contains("text/plain")) {
                    return failure(url, "Unsupported content type: " + contentType);
                }

                // Bot challenge detection — immediate, no retry
                if (isBotChallengePage(body)) {
                    log.info("Bot challenge detected for {} — signaling Selenium fallback", url);
                    return botChallenge(url, BOT_CHALLENGE_ERROR);
                }

                // Convert HTML to markdown
                String markdown = htmlSanitizer.toMarkdown(body, url);

                // Thin content — likely JS-only page, signal fallback
                if (markdown.length() < 50) {
                    log.info("Thin content ({} chars) for {} — signaling Selenium", markdown.length(), url);
                    return botChallenge(url, "Thin content: " + markdown.length() + " chars");
                }

                log.info("HTTP fetch success (HTML): {} ({} chars)", url, markdown.length());
                return CrawlResult.SubPageResult.builder()
                        .url(url).markdownContent(markdown)
                        .crawledAt(Instant.now()).success(true)
                        .build();

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return failure(url, "Interrupted");
            } catch (java.net.http.HttpTimeoutException e) {
                // Timeout — might work with Selenium (slower but more patient)
                log.info("HTTP timeout for {} — signaling Selenium fallback", url);
                return botChallenge(url, "HTTP timeout");
            } catch (Exception e) {
                log.debug("HTTP fetch error for {}: {}", url, e.getMessage());
                return botChallenge(url, "HTTP error: " + e.getMessage());
            }
        }

        // Exhausted 429 retries
        return botChallenge(url, "Rate limited after " + MAX_429_RETRIES + " retries");
    }

    /**
     * Bot challenge detection ported from intuit-demo/crawler.
     * Checks HTML size, visible text length, and known WAF/CAPTCHA markers.
     */
    private boolean isBotChallengePage(String html) {
        if (html == null || html.length() < MIN_CONTENT_LENGTH) return true;

        String htmlLower = html.toLowerCase();

        long signalCount = BOT_CHALLENGE_SIGNALS.stream()
                .filter(s -> htmlLower.contains(s.toLowerCase()))
                .count();

        // Extract rough visible text
        String visibleText = html.replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ").trim();

        // Plenty of visible text = real content, even if some markers present
        if (visibleText.length() > 500) return false;

        // Very thin visible text = almost certainly a challenge/JS-only page
        if (visibleText.length() < 100) return true;

        // Any challenge signal with thin content = challenge
        return signalCount > 0;
    }

    /**
     * Detect JSON body by checking if content starts with { or [
     * (handles cases where Content-Type header is missing or wrong).
     */
    private boolean isJsonBody(String body) {
        if (body == null || body.isBlank()) return false;
        String trimmed = body.stripLeading();
        return trimmed.startsWith("{") || trimmed.startsWith("[");
    }

    private String decodeBody(HttpResponse<byte[]> response) throws Exception {
        byte[] bodyBytes = response.body();
        String encoding = response.headers()
                .firstValue("Content-Encoding").orElse("");

        if (encoding.contains("gzip") || isGzip(bodyBytes)) {
            bodyBytes = decompressGzip(bodyBytes);
        }

        return new String(bodyBytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    private boolean isGzip(byte[] data) {
        return data.length > 2 && (data[0] & 0xff) == 0x1f && (data[1] & 0xff) == 0x8b;
    }

    private byte[] decompressGzip(byte[] compressed) throws Exception {
        try (var gis = new GZIPInputStream(new ByteArrayInputStream(compressed));
             var bos = new ByteArrayOutputStream()) {
            gis.transferTo(bos);
            return bos.toByteArray();
        }
    }

    private String getRandomUserAgent() {
        return USER_AGENTS.get(random.nextInt(USER_AGENTS.size()));
    }

    /** Mark result as bot challenge — caller should try Selenium immediately. */
    private CrawlResult.SubPageResult botChallenge(String url, String reason) {
        return CrawlResult.SubPageResult.builder()
                .url(url).crawledAt(Instant.now()).success(false)
                .errorMessage(reason).build();
    }

    private CrawlResult.SubPageResult failure(String url, String error) {
        return CrawlResult.SubPageResult.builder()
                .url(url).crawledAt(Instant.now()).success(false)
                .errorMessage(error).build();
    }

    @Override
    public boolean canHandle(String url) { return true; }

    @Override
    public int priority() { return 1; }

    @Override
    public String name() { return "http-fetch"; }
}
