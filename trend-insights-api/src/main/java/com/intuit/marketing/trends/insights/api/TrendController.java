package com.intuit.marketing.trends.insights.api;

import com.intuit.marketing.trends.common.model.Trend;
import com.intuit.marketing.trends.insights.service.TrendService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST endpoints for browsing trending topics.
 * Supports filtering by category, freshness, and popularity.
 */
@RestController
@RequestMapping("/api/v1/trends")
@RequiredArgsConstructor
public class TrendController {

    private final TrendService trendService;

    @GetMapping
    public ResponseEntity<List<Trend>> getAllTrends() {
        return ResponseEntity.ok(trendService.getAllTrends());
    }

    @GetMapping("/top")
    public ResponseEntity<List<Trend>> getTopTrends(
            @RequestParam(defaultValue = "20") int limit) {
        return ResponseEntity.ok(trendService.getTopTrends(limit));
    }

    @GetMapping("/fresh")
    public ResponseEntity<List<Trend>> getFreshTrends(
            @RequestParam(defaultValue = "3") int days) {
        return ResponseEntity.ok(trendService.getFreshTrends(days));
    }

    @GetMapping("/category/{category}")
    public ResponseEntity<List<Trend>> getTrendsByCategory(
            @PathVariable String category) {
        return ResponseEntity.ok(trendService.getTrendsByCategory(category));
    }

    @GetMapping("/{topic}")
    public ResponseEntity<Trend> getTrendByTopic(@PathVariable String topic) {
        Trend trend = trendService.getTrendByTopic(topic);
        if (trend == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(trend);
    }
}
