package com.intuit.marketing.trends.common.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * Result of a web crawl operation containing sanitized markdown content.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CrawlResult {

    private String sourceUrl;
    private String markdownContent;
    private Instant crawledAt;
    private int pagesCrawled;
    private int depth;
    private List<SubPageResult> subPages;
    private boolean success;
    private String errorMessage;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SubPageResult {
        private String url;
        private String markdownContent;
        private Instant crawledAt;
        private boolean success;
        private String errorMessage;
    }

    public String getStitchedContent() {
        StringBuilder sb = new StringBuilder();
        sb.append("# Crawl Source: ").append(sourceUrl).append("\n");
        sb.append("**Crawled at:** ").append(crawledAt).append("\n");
        sb.append("**Pages crawled:** ").append(pagesCrawled).append("\n\n");
        sb.append("---\n\n");

        if (markdownContent != null) {
            sb.append("## Main Page\n");
            sb.append("**URL:** ").append(sourceUrl).append("\n\n");
            sb.append(markdownContent).append("\n\n");
        }

        if (subPages != null) {
            for (SubPageResult subPage : subPages) {
                if (subPage.isSuccess() && subPage.getMarkdownContent() != null) {
                    sb.append("---\n\n");
                    sb.append("## Sub Page\n");
                    sb.append("**URL:** ").append(subPage.getUrl()).append("\n");
                    sb.append("**Crawled at:** ").append(subPage.getCrawledAt()).append("\n\n");
                    sb.append(subPage.getMarkdownContent()).append("\n\n");
                }
            }
        }

        return sb.toString();
    }
}
