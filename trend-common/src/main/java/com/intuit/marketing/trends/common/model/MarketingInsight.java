package com.intuit.marketing.trends.common.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * A natural language marketing insight derived from identified trends.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MarketingInsight {

    private String id;
    private String title;
    private String description;
    private String actionableAdvice;
    private double relevanceScore;
    private List<String> relatedTrends;
    private String category;
    private Instant generatedAt;
    private MailchimpIntegration mailchimpIntegration;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MailchimpIntegration {
        private String suggestedSubjectLine;
        private String suggestedContentTheme;
        private List<String> suggestedTags;
        private String targetAudience;
        private String bestSendTime;
    }
}
