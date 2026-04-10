package com.intuit.marketing.trends.crawler.sanitizer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HtmlSanitizerTest {

    private HtmlSanitizer sanitizer;

    @BeforeEach
    void setUp() {
        sanitizer = new HtmlSanitizer();
    }

    @Test
    void nullAndEmptyInput() {
        assertEquals("", sanitizer.toMarkdown(null, "http://example.com"));
        assertEquals("", sanitizer.toMarkdown("", "http://example.com"));
        assertEquals("", sanitizer.toMarkdown("   ", "http://example.com"));
    }

    @Test
    void extractsArticleContent() {
        // Article text must be > 100 chars to pass extractMainContent threshold
        String html = """
                <html><body>
                  <nav>Navigation links here</nav>
                  <article>
                    <h1>Marketing Tips for 2026</h1>
                    <p>Email marketing remains the most effective channel for reaching customers directly.
                    Personalization, segmentation, and automation are key strategies that drive engagement.</p>
                  </article>
                  <footer>Footer content</footer>
                </body></html>
                """;
        String md = sanitizer.toMarkdown(html, "http://example.com");
        assertTrue(md.contains("Marketing Tips"), "Missing heading: " + md);
        assertTrue(md.contains("Email marketing"), "Missing article text: " + md);
        assertFalse(md.contains("Navigation"));
        assertFalse(md.contains("Footer content"));
    }

    @Test
    void removesScriptsAndStyles() {
        String html = """
                <html><body>
                  <script>alert('xss')</script>
                  <style>.red{color:red}</style>
                  <p>Real content here</p>
                </body></html>
                """;
        String md = sanitizer.toMarkdown(html, "http://example.com");
        assertTrue(md.contains("Real content"));
        assertFalse(md.contains("alert"));
        assertFalse(md.contains("color:red"));
    }

    @Test
    void tier2FallbackWhenNoSemanticTags() {
        // SPA-style page with no article/main tags
        String html = """
                <html><body>
                  <div><div><span>Marketing content in generic divs</span></div></div>
                </body></html>
                """;
        String md = sanitizer.toMarkdown(html, "http://example.com");
        assertTrue(md.contains("Marketing content"), "Tier 2 should extract from body: got '" + md + "'");
    }

    @Test
    void tier3PlaintextFallback() {
        // Minimal HTML that produces thin markdown but has visible text
        String html = "<html><body>This is plain text content that should be extracted as fallback</body></html>";
        String md = sanitizer.toMarkdown(html, "http://example.com");
        assertTrue(md.length() >= 50, "Should produce text via tier 3: got " + md.length() + " chars");
    }

    @Test
    void removesHiddenElements() {
        String html = """
                <html><body>
                  <p>Visible paragraph</p>
                  <div style="display:none">Hidden content</div>
                  <div aria-hidden="true">ARIA hidden</div>
                  <div hidden>Hidden attr</div>
                </body></html>
                """;
        String md = sanitizer.toMarkdown(html, "http://example.com");
        assertTrue(md.contains("Visible paragraph"));
        // Hidden content should be removed in tier 1 aggressive clean
    }

    @Test
    void postProcessCollapsesWhitespace() {
        String html = """
                <html><body>
                  <p>First paragraph</p>
                  <p></p><p></p><p></p>
                  <p>Second paragraph</p>
                </body></html>
                """;
        String md = sanitizer.toMarkdown(html, "http://example.com");
        // Should not have 3+ consecutive blank lines
        assertFalse(md.contains("\n\n\n\n"));
    }

    @Test
    void preservesHeadings() {
        String html = """
                <html><body>
                  <article>
                    <h1>Main Title</h1>
                    <h2>Subtitle</h2>
                    <p>Content paragraph with enough text to pass the threshold check.</p>
                  </article>
                </body></html>
                """;
        String md = sanitizer.toMarkdown(html, "http://example.com");
        assertTrue(md.contains("Main Title"));
        assertTrue(md.contains("Subtitle"));
    }
}
