package com.intuit.marketing.trends.crawler.engine;

import com.intuit.marketing.trends.common.model.AuthConfig;
import com.intuit.marketing.trends.common.model.AuthType;
import com.intuit.marketing.trends.common.model.CrawlResult;
import com.intuit.marketing.trends.crawler.sanitizer.HtmlSanitizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HttpFetchEngineTest {

    private HttpFetchEngine engine;

    @BeforeEach
    void setUp() {
        engine = new HttpFetchEngine(new HtmlSanitizer());
    }

    @Test
    void engineMetadata() {
        assertEquals("http-fetch", engine.name());
        assertEquals(1, engine.priority());
        assertTrue(engine.canHandle("https://example.com"));
    }

    @Test
    void invalidUrlReturnsFailure() {
        CrawlResult.SubPageResult result = engine.crawlPage("not-a-url", AuthConfig.NONE);
        assertFalse(result.isSuccess());
    }

    @Test
    void crawlPublicPageReturnsContent() {
        // httpbin is a reliable test endpoint
        CrawlResult.SubPageResult result = engine.crawlPage(
                "https://httpbin.org/html", AuthConfig.NONE);
        assertTrue(result.isSuccess(), "Expected success: " + result.getErrorMessage());
        assertNotNull(result.getMarkdownContent());
        assertTrue(result.getMarkdownContent().length() > 50);
    }

    @Test
    void crawlJsonEndpointReturnsJsonBlock() {
        CrawlResult.SubPageResult result = engine.crawlPage(
                "https://httpbin.org/json", AuthConfig.NONE);
        assertTrue(result.isSuccess(), "Expected success: " + result.getErrorMessage());
        assertTrue(result.getMarkdownContent().contains("```json"),
                "Expected JSON code block in markdown");
    }

    @Test
    void notFoundReturnsFailure() {
        CrawlResult.SubPageResult result = engine.crawlPage(
                "https://httpbin.org/status/404", AuthConfig.NONE);
        assertFalse(result.isSuccess());
        assertTrue(result.getErrorMessage().contains("404"));
    }

    @Test
    void bearerTokenApplied() {
        AuthConfig auth = AuthConfig.builder()
                .authType(AuthType.BEARER_TOKEN)
                .token("test-token-123")
                .build();

        // httpbin/bearer returns 200 only with valid auth, but we just verify no crash
        CrawlResult.SubPageResult result = engine.crawlPage(
                "https://httpbin.org/bearer", auth);
        // httpbin returns 200 for any Bearer token
        assertTrue(result.isSuccess(), "Bearer auth should work: " + result.getErrorMessage());
    }

    @Test
    void queryParamAuthApplied() {
        AuthConfig auth = AuthConfig.builder()
                .authType(AuthType.QUERY_PARAM)
                .token("my-token")
                .queryParamName("access_token")
                .build();

        // httpbin/get reflects query params in response
        CrawlResult.SubPageResult result = engine.crawlPage(
                "https://httpbin.org/get", auth);
        assertTrue(result.isSuccess());
        assertTrue(result.getMarkdownContent().contains("my-token"),
                "Token should appear in query params");
    }
}
