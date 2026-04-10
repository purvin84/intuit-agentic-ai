package com.intuit.marketing.trends.insights.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intuit.marketing.trends.common.model.MarketingInsight;
import com.intuit.marketing.trends.common.model.Trend;
import com.intuit.marketing.trends.common.service.BedrockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Generates marketing insights from trending topics using LLM.
 * Insights are cached for 1 hour as per requirements.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InsightGenerationService {

    private final TrendService trendService;
    private final BedrockService bedrockService;
    private final ObjectMapper objectMapper;

    /**
     * Generate marketing insights from trends over the last 3 days.
     * Results are cached for 1 hour.
     */
    @Cacheable(value = "insights", key = "'marketing-insights'")
    public List<MarketingInsight> generateInsights() {
        log.info("Generating marketing insights from trends (last 3 days)");

        List<Trend> freshTrends = trendService.getFreshTrends(3);
        if (freshTrends.isEmpty()) {
            log.info("No fresh trends found, returning empty insights");
            return List.of();
        }

        // Sort by popularity and take top 20 for insight generation
        List<Trend> topTrends = freshTrends.stream()
                .sorted(Comparator.comparingDouble(Trend::getPopularityScore).reversed())
                .limit(20)
                .collect(Collectors.toList());

        return requestLlmInsights(topTrends);
    }

    /**
     * Generate insights focused on a single trending topic.
     * Fetches the trend + its related topics from DDB for full context.
     * Cached per topic for 1 hour.
     */
    @Cacheable(value = "insights", key = "'topic-' + #topic")
    public List<MarketingInsight> generateInsightsForTopic(String topic) {
        log.info("Generating focused insights for topic: {}", topic);

        Trend trend = trendService.getTrendByTopic(topic);
        if (trend == null) {
            log.warn("Topic not found: {}", topic);
            return List.of();
        }

        // Gather related trends for cross-pollination context
        List<Trend> relatedTrends = new ArrayList<>();
        if (trend.getRelatedTopics() != null) {
            for (String related : trend.getRelatedTopics()) {
                Trend rt = trendService.getTrendByTopic(related);
                if (rt != null) relatedTrends.add(rt);
            }
        }

        return requestTopicInsights(trend, relatedTrends);
    }

    private List<MarketingInsight> requestTopicInsights(Trend topic, List<Trend> relatedTrends) {
        String systemPrompt = """
                You are a senior marketing strategist at Mailchimp. Generate deep-dive
                actionable insights for a SPECIFIC marketing trend. Focus exclusively on
                this trend and how marketers can leverage it. Each insight should:
                1. Be specific to this trend (not generic marketing advice)
                2. Include concrete, actionable steps
                3. Tie back to email marketing campaigns
                4. Include Mailchimp-specific suggestions (subject lines, content themes, tags)

                Return a JSON array of insight objects with these fields:
                - title: Concise insight title (5-10 words)
                - description: 2-3 sentence explanation specific to this trend
                - actionable_advice: Specific steps marketers can take right now
                - relevance_score: 1-10 how relevant for email marketing
                - related_trends: Array of related trend topics
                - category: Marketing category
                - mailchimp_integration: Object with:
                  - suggested_subject_line: An email subject line leveraging this trend
                  - suggested_content_theme: Content theme for campaigns
                  - suggested_tags: Array of Mailchimp audience tags
                  - target_audience: Who to target
                  - best_send_time: When to send (e.g., "Tuesday morning")
                """;

        StringBuilder userPromptBuilder = new StringBuilder();
        userPromptBuilder.append(String.format("""
                Generate 3-5 deep-dive marketing insights for this specific trend:

                TREND: %s
                Category: %s
                Popularity: %.1f
                Summary: %s
                """, topic.getTopic(), topic.getCategory(), topic.getPopularityScore(),
                topic.getSummary() != null ? topic.getSummary() : "N/A"));

        if (!relatedTrends.isEmpty()) {
            userPromptBuilder.append("\nRELATED TRENDS (use for cross-pollination):\n");
            for (Trend rt : relatedTrends) {
                userPromptBuilder.append(String.format("- %s (category: %s, summary: %s)\n",
                        rt.getTopic(), rt.getCategory(),
                        rt.getSummary() != null ? rt.getSummary() : "N/A"));
            }
        }

        if (topic.getSourceUrls() != null && !topic.getSourceUrls().isEmpty()) {
            userPromptBuilder.append("\nSOURCE URLs where this trend was observed:\n");
            topic.getSourceUrls().forEach(url -> userPromptBuilder.append("- ").append(url).append("\n"));
        }

        userPromptBuilder.append("\nFocus ONLY on this trend. Return as a JSON array.");

        try {
            String response = bedrockService.invokeLlm(systemPrompt, userPromptBuilder.toString());
            String jsonArray = extractJsonArray(response);

            List<Map<String, Object>> rawInsights = objectMapper.readValue(
                    jsonArray, new TypeReference<List<Map<String, Object>>>() {});

            return rawInsights.stream()
                    .map(this::mapToInsight)
                    .sorted(Comparator.comparingDouble(MarketingInsight::getRelevanceScore).reversed())
                    .collect(Collectors.toList());

        } catch (Exception e) {
            log.error("Failed to generate topic insights for {}", topic.getTopic(), e);
            return List.of();
        }
    }

    private List<MarketingInsight> requestLlmInsights(List<Trend> trends) {
        String systemPrompt = """
                You are a senior marketing strategist at Mailchimp. Generate actionable
                marketing insights from trending topics. Each insight should:
                1. Be written in natural language for marketers
                2. Include specific, actionable advice
                3. Tie back to email marketing campaigns
                4. Include Mailchimp-specific suggestions (subject lines, content themes, tags)

                Return a JSON array of insight objects with these fields:
                - title: Concise insight title (5-10 words)
                - description: 2-3 sentence explanation of the trend and its marketing implications
                - actionable_advice: Specific steps marketers can take right now
                - relevance_score: 1-10 how relevant for email marketing
                - related_trends: Array of related trend topics
                - category: Marketing category
                - mailchimp_integration: Object with:
                  - suggested_subject_line: An email subject line leveraging this trend
                  - suggested_content_theme: Content theme for campaigns
                  - suggested_tags: Array of Mailchimp audience tags
                  - target_audience: Who to target
                  - best_send_time: When to send (e.g., "Tuesday morning")
                """;

        String trendsJson = trends.stream()
                .map(t -> String.format(
                        "- %s (category: %s, popularity: %.1f, summary: %s)",
                        t.getTopic(), t.getCategory(), t.getPopularityScore(),
                        t.getSummary() != null ? t.getSummary() : "N/A"))
                .collect(Collectors.joining("\n"));

        String userPrompt = String.format("""
                Generate marketing insights from these trending topics:

                %s

                Create 5-10 actionable marketing insights. Order them by relevance for
                email marketing campaigns. Return as a JSON array.
                """, trendsJson);

        try {
            String response = bedrockService.invokeLlm(systemPrompt, userPrompt);
            String jsonArray = extractJsonArray(response);

            List<Map<String, Object>> rawInsights = objectMapper.readValue(
                    jsonArray, new TypeReference<List<Map<String, Object>>>() {});

            return rawInsights.stream()
                    .map(this::mapToInsight)
                    .sorted(Comparator.comparingDouble(MarketingInsight::getRelevanceScore).reversed())
                    .collect(Collectors.toList());

        } catch (Exception e) {
            log.error("Failed to generate insights from LLM", e);
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    private MarketingInsight mapToInsight(Map<String, Object> raw) {
        MarketingInsight.MailchimpIntegration integration = null;

        Object mcObj = raw.get("mailchimp_integration");
        if (mcObj instanceof Map<?, ?> mcRaw) {
            @SuppressWarnings("unchecked")
            Map<String, Object> mc = (Map<String, Object>) mcRaw;
            integration = MarketingInsight.MailchimpIntegration.builder()
                    .suggestedSubjectLine((String) mc.getOrDefault("suggested_subject_line", ""))
                    .suggestedContentTheme((String) mc.getOrDefault("suggested_content_theme", ""))
                    .suggestedTags(mc.get("suggested_tags") instanceof List<?> tags ?
                            tags.stream().map(Object::toString).collect(Collectors.toList()) :
                            List.of())
                    .targetAudience((String) mc.getOrDefault("target_audience", ""))
                    .bestSendTime((String) mc.getOrDefault("best_send_time", ""))
                    .build();
        }

        return MarketingInsight.builder()
                .id(UUID.randomUUID().toString())
                .title((String) raw.getOrDefault("title", ""))
                .description((String) raw.getOrDefault("description", ""))
                .actionableAdvice((String) raw.getOrDefault("actionable_advice", ""))
                .relevanceScore(raw.get("relevance_score") instanceof Number n ?
                        n.doubleValue() : 5.0)
                .relatedTrends(raw.get("related_trends") instanceof List<?> list ?
                        list.stream().map(Object::toString).collect(Collectors.toList()) :
                        List.of())
                .category((String) raw.getOrDefault("category", "general"))
                .generatedAt(Instant.now())
                .mailchimpIntegration(integration)
                .build();
    }

    private String extractJsonArray(String text) {
        int start = text.indexOf('[');
        int end = text.lastIndexOf(']');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return "[]";
    }
}
