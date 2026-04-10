package com.intuit.marketing.trends.insights.api;

import com.intuit.marketing.trends.common.model.MarketingInsight;
import com.intuit.marketing.trends.insights.service.InsightGenerationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST endpoints for marketing insights.
 * Supports both broad insights (all trends) and topic-focused deep dives.
 */
@RestController
@RequestMapping("/api/v1/insights")
@RequiredArgsConstructor
public class InsightController {

    private final InsightGenerationService insightService;

    /** Broad insights from all fresh trends (cached 1 hour). */
    @GetMapping
    public ResponseEntity<List<MarketingInsight>> getInsights() {
        return ResponseEntity.ok(insightService.generateInsights());
    }

    /**
     * Deep-dive insights for a specific trending topic.
     * GET /api/v1/insights/topic/{topic}
     *
     * Returns 3-5 actionable insights focused exclusively on the given trend,
     * including its related topics for cross-pollination.
     */
    @GetMapping("/topic/{topic}")
    public ResponseEntity<List<MarketingInsight>> getInsightsForTopic(@PathVariable String topic) {
        List<MarketingInsight> insights = insightService.generateInsightsForTopic(topic);
        if (insights.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(insights);
    }
}
