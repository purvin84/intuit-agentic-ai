package com.intuit.marketing.trends.common.util;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UrlUtilsTest {

    @Test
    void validHttpUrls() {
        assertTrue(UrlUtils.isValidCrawlUrl("https://example.com"));
        assertTrue(UrlUtils.isValidCrawlUrl("http://example.com/path"));
        assertTrue(UrlUtils.isValidCrawlUrl("https://blog.hubspot.com/marketing"));
    }

    @Test
    void rejectsNonHttpSchemes() {
        assertFalse(UrlUtils.isValidCrawlUrl("ftp://example.com"));
        assertFalse(UrlUtils.isValidCrawlUrl("javascript:alert(1)"));
        assertFalse(UrlUtils.isValidCrawlUrl("mailto:a@b.com"));
        assertFalse(UrlUtils.isValidCrawlUrl("tel:555-1234"));
    }

    @Test
    void rejectsFileExtensions() {
        assertFalse(UrlUtils.isValidCrawlUrl("https://example.com/image.jpg"));
        assertFalse(UrlUtils.isValidCrawlUrl("https://example.com/doc.pdf"));
        assertFalse(UrlUtils.isValidCrawlUrl("https://example.com/style.css"));
        assertFalse(UrlUtils.isValidCrawlUrl("https://example.com/app.js"));
    }

    @Test
    void rejectsTrapPatterns() {
        assertFalse(UrlUtils.isValidCrawlUrl("https://example.com/logout"));
        assertFalse(UrlUtils.isValidCrawlUrl("https://example.com/unsubscribe"));
        assertFalse(UrlUtils.isValidCrawlUrl("https://example.com#anchor"));
    }

    @Test
    void rejectsNullAndBlank() {
        assertFalse(UrlUtils.isValidCrawlUrl(null));
        assertFalse(UrlUtils.isValidCrawlUrl(""));
        assertFalse(UrlUtils.isValidCrawlUrl("   "));
    }

    @Test
    void normalizeRemovesFragment() {
        String result = UrlUtils.normalize("https://example.com/page#section");
        assertFalse(result.contains("#"));
    }

    @Test
    void normalizeRemovesTrailingSlash() {
        assertEquals("https://example.com", UrlUtils.normalize("https://example.com/"));
    }

    @Test
    void normalizeRemovesSessionIds() {
        // Pattern matches: session_id, sid, jsessionid, phpsessid
        String result = UrlUtils.normalize("https://example.com/page?jsessionid=abc123");
        assertFalse(result.contains("jsessionid"), "jsessionid not removed: " + result);
        assertFalse(result.contains("abc123"), "session value not removed: " + result);

        result = UrlUtils.normalize("https://example.com/page?phpsessid=xyz");
        assertFalse(result.contains("phpsessid"), "phpsessid not removed: " + result);
    }

    @Test
    void normalizePreservesNonSessionParams() {
        String result = UrlUtils.normalize("https://example.com/page?category=marketing");
        assertTrue(result.contains("category=marketing"));
    }

    @Test
    void extractDomain() {
        assertEquals("example.com", UrlUtils.extractDomain("https://example.com/path"));
        assertEquals("blog.hubspot.com", UrlUtils.extractDomain("https://blog.hubspot.com/marketing"));
        assertNull(UrlUtils.extractDomain("not-a-url"));
    }

    @Test
    void sameDomain() {
        assertTrue(UrlUtils.isSameDomain(
                "https://example.com/page1", "https://example.com/page2"));
        assertFalse(UrlUtils.isSameDomain(
                "https://example.com/page", "https://other.com/page"));
    }
}
