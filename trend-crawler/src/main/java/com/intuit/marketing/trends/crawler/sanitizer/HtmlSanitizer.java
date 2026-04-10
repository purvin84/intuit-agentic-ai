package com.intuit.marketing.trends.crawler.sanitizer;

import com.vladsch.flexmark.ext.autolink.AutolinkExtension;
import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.html2md.converter.FlexmarkHtmlConverter;
import com.vladsch.flexmark.util.data.MutableDataSet;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.util.Arrays;
import java.util.Set;

/**
 * Three-tier HTML-to-Markdown pipeline with plaintext fallback.
 *
 * Tier 1: Clean DOM → extract main content via semantic selectors → Flexmark convert
 * Tier 2: If thin (<50 chars), skip aggressive cleaning → convert full body
 * Tier 3: If still thin, extract raw visible text (like intuit-demo fallback)
 *
 * This ensures sites with no semantic HTML (WSJ, SPAs, Next.js apps) still
 * produce usable content.
 */
@Slf4j
public class HtmlSanitizer {

    private final FlexmarkHtmlConverter converter;

    private static final Set<String> REMOVE_TAGS = Set.of(
            "script", "style", "noscript", "iframe", "svg", "canvas",
            "video", "audio", "source", "picture", "object", "embed"
    );

    private static final Set<String> REMOVE_STRUCTURAL = Set.of(
            "nav", "footer", "header",
            "[role=navigation]", "[role=banner]", "[role=contentinfo]"
    );

    private static final Set<String> REMOVE_CLASSES = Set.of(
            ".nav", ".navbar", ".footer", ".header",
            ".ad", ".ads", ".advertisement", ".banner",
            ".cookie-banner", ".popup", ".modal", ".overlay",
            ".social-share", ".comments", ".breadcrumb",
            "[aria-hidden=true]", "[hidden]"
    );

    private static final String[] MAIN_CONTENT_SELECTORS = {
            "article",
            "main",
            "[role=main]",
            ".post-content", ".article-content", ".entry-content", ".page-content",
            "#content", ".content",
            "#main", ".main",
            // Modern frameworks / news sites
            "[data-module-zone]", "[data-testid=content]",
            ".story-body", ".article-body", ".wsj-snippet-body",
            "[class*=article]", "[class*=story]", "[class*=post-body]"
    };

    public HtmlSanitizer() {
        MutableDataSet options = new MutableDataSet();
        options.set(FlexmarkHtmlConverter.SETEXT_HEADINGS, false);
        options.set(FlexmarkHtmlConverter.OUTPUT_ATTRIBUTES_ID, false);
        options.set(FlexmarkHtmlConverter.BR_AS_EXTRA_BLANK_LINES, false);

        this.converter = FlexmarkHtmlConverter.builder(options)
                .extensions(Arrays.asList(
                        TablesExtension.create(),
                        StrikethroughExtension.create(),
                        AutolinkExtension.create()
                ))
                .build();
    }

    public String toMarkdown(String html, String sourceUrl) {
        if (html == null || html.isBlank()) return "";

        try {
            Document doc = Jsoup.parse(html, sourceUrl);

            // === Tier 1: Semantic extraction with aggressive cleaning ===
            Document cleanDoc = doc.clone();
            cleanDom(cleanDoc);
            Element mainContent = extractMainContent(cleanDoc);
            String markdown = convert(mainContent.html());

            if (markdown.length() >= 50) {
                log.debug("Tier 1 success for {} ({} chars)", sourceUrl, markdown.length());
                return markdown;
            }

            // === Tier 2: Light cleaning, convert full body ===
            Document lightDoc = doc.clone();
            lightCleanDom(lightDoc);  // Only remove scripts/styles, keep structure
            String bodyHtml = lightDoc.body() != null ? lightDoc.body().html() : "";
            markdown = convert(bodyHtml);

            if (markdown.length() >= 50) {
                log.debug("Tier 2 success for {} ({} chars)", sourceUrl, markdown.length());
                return markdown;
            }

            // === Tier 3: Raw text extraction (last resort) ===
            String plainText = extractPlainText(doc);
            if (plainText.length() >= 50) {
                log.debug("Tier 3 (plaintext) for {} ({} chars)", sourceUrl, plainText.length());
                return plainText;
            }

            log.warn("All tiers produced thin content for {}", sourceUrl);
            return markdown.isEmpty() ? plainText : markdown;

        } catch (Exception e) {
            log.error("Sanitization failed for {}, falling back to text extraction", sourceUrl, e);
            return extractPlainText(Jsoup.parse(html, sourceUrl));
        }
    }

    private String convert(String innerHtml) {
        String md = converter.convert(innerHtml);
        return postProcess(md);
    }

    /**
     * Aggressive cleaning: removes nav, footer, header, ads, empty elements.
     * Good for sites with semantic HTML (blogs, CMS pages).
     */
    private void cleanDom(Document doc) {
        for (String tag : REMOVE_TAGS) {
            doc.select(tag).remove();
        }
        for (String sel : REMOVE_STRUCTURAL) {
            try { doc.select(sel).remove(); } catch (Exception ignored) {}
        }
        for (String sel : REMOVE_CLASSES) {
            try { doc.select(sel).remove(); } catch (Exception ignored) {}
        }
        // Remove display:none
        try { doc.select("[style*='display:none']").remove(); } catch (Exception ignored) {}
    }

    /**
     * Light cleaning: only remove non-content tags (scripts, styles, SVG).
     * Preserves structural elements. Good for SPAs and JS-rendered sites.
     */
    private void lightCleanDom(Document doc) {
        for (String tag : REMOVE_TAGS) {
            doc.select(tag).remove();
        }
    }

    private Element extractMainContent(Document doc) {
        for (String selector : MAIN_CONTENT_SELECTORS) {
            try {
                Elements elements = doc.select(selector);
                if (!elements.isEmpty()) {
                    Element candidate = elements.first();
                    if (candidate != null && candidate.text().length() > 100) {
                        return candidate;
                    }
                }
            } catch (Exception ignored) {}
        }
        return doc.body() != null ? doc.body() : doc;
    }

    /**
     * Plaintext fallback — extracts all visible text from the HTML.
     * Similar to intuit-demo/crawler HtmlToMarkdownConverter.extractPlainText().
     */
    private String extractPlainText(Document doc) {
        try {
            // Light clean only (keep structure)
            for (String tag : REMOVE_TAGS) {
                doc.select(tag).remove();
            }
            String text = doc.text();
            // Basic formatting: break into lines at sentence boundaries
            text = text.replaceAll("\\. ", ".\n");
            text = text.replaceAll("\\s{2,}", " ");
            return text.strip();
        } catch (Exception e) {
            return "";
        }
    }

    private String postProcess(String markdown) {
        if (markdown == null) return "";
        String result = markdown;
        result = result.replaceAll("(\n\\s*){3,}", "\n\n");
        result = result.replaceAll("[ \t]+\n", "\n");
        result = result.replaceAll("\\[\\s*]\\([^)]+\\)", "");
        result = result.replaceAll("\\*\\*\\s*\\*\\*", "");
        result = result.replaceAll("([^\n])\n(#{1,6} )", "$1\n\n$2");
        result = result.replaceAll("(---\n){2,}", "---\n");
        return result.strip();
    }
}
