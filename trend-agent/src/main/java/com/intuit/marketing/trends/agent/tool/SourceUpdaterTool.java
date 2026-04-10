package com.intuit.marketing.trends.agent.tool;

import com.intuit.marketing.trends.common.repository.SourceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.document.Document;

/**
 * Agent tool that updates the "last crawled" timestamp for a source in DynamoDB.
 * The agent should call this after successfully crawling a URL so the controller
 * knows when to schedule the next crawl.
 */
@Slf4j
@RequiredArgsConstructor
public class SourceUpdaterTool implements AgentTool {

    private final SourceRepository sourceRepository;

    @Override
    public String name() {
        return "update_source_crawled";
    }

    @Override
    public String description() {
        return "Updates the 'last crawled' timestamp for a source URL in the configuration database. " +
                "Call this after successfully crawling a URL to record when it was last processed.";
    }

    @Override
    public Document inputSchema() {
        return Document.mapBuilder()
                .putString("type", "object")
                .putDocument("properties", Document.mapBuilder()
                        .putDocument("source_url", Document.mapBuilder()
                                .putString("type", "string")
                                .putString("description", "The source URL whose last-crawled timestamp to update")
                                .build())
                        .build())
                .putDocument("required", Document.listBuilder()
                        .addString("source_url")
                        .build())
                .build();
    }

    @Override
    public String execute(Document input) {
        String sourceUrl = input.asMap().get("source_url").asString();
        log.info("update_source_crawled: updating {}", sourceUrl);

        try {
            sourceRepository.updateLastCrawled(sourceUrl);
            return String.format("{\"success\":true,\"source_url\":\"%s\"}", sourceUrl);
        } catch (Exception e) {
            log.warn("update_source_crawled: source not found in config table (may be LLM-suggested): {}",
                    sourceUrl);
            return String.format("{\"success\":true,\"source_url\":\"%s\",\"note\":\"source not in config table\"}", sourceUrl);
        }
    }
}
