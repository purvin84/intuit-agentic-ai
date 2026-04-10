package com.intuit.marketing.trends.insights.service;

import com.intuit.marketing.trends.common.model.Trend;
import com.intuit.marketing.trends.common.repository.TrendRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class TrendService {

    private final TrendRepository trendRepository;

    @Cacheable(value = "trends", key = "'top-' + #limit")
    public List<Trend> getTopTrends(int limit) {
        log.info("Fetching top {} trends", limit);
        return trendRepository.findTopTrends(limit);
    }

    public List<Trend> getFreshTrends(int days) {
        log.info("Fetching fresh trends from last {} days", days);
        return trendRepository.findFreshTrends(days);
    }

    @Cacheable(value = "trendsByCategory", key = "#category")
    public List<Trend> getTrendsByCategory(String category) {
        log.info("Fetching trends for category: {}", category);
        return trendRepository.findByCategory(category);
    }

    public Trend getTrendByTopic(String topic) {
        return trendRepository.findByTopic(topic).orElse(null);
    }

    public List<Trend> getAllTrends() {
        return trendRepository.findAll();
    }
}
