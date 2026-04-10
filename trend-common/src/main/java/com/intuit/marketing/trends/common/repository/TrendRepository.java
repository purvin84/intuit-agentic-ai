package com.intuit.marketing.trends.common.repository;

import com.intuit.marketing.trends.common.model.Trend;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.ScanEnhancedRequest;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Repository
public class TrendRepository {

    private final DynamoDbTable<Trend> trendTable;

    public TrendRepository(DynamoDbEnhancedClient enhancedClient,
                           @Value("${dynamodb.table.trend:TrendTopics}") String tableName) {
        this.trendTable = enhancedClient.table(tableName, TableSchema.fromBean(Trend.class));
    }

    public List<Trend> findAll() {
        return trendTable.scan(ScanEnhancedRequest.builder().build())
                .items()
                .stream()
                .collect(Collectors.toList());
    }

    public List<Trend> findFreshTrends(int days) {
        Instant cutoff = Instant.now().minusSeconds(days * 24L * 3600);
        return findAll().stream()
                .filter(t -> t.getLatestTimestamp() != null && t.getLatestTimestamp().isAfter(cutoff))
                .sorted(Comparator.comparingDouble(Trend::getPopularityScore).reversed())
                .collect(Collectors.toList());
    }

    public List<Trend> findTopTrends(int limit) {
        return findAll().stream()
                .filter(Trend::isFresh)
                .sorted(Comparator.comparingDouble(Trend::getPopularityScore).reversed())
                .limit(limit)
                .collect(Collectors.toList());
    }

    public Optional<Trend> findByTopic(String topic) {
        Key key = Key.builder().partitionValue(topic).build();
        Trend trend = trendTable.getItem(key);
        return Optional.ofNullable(trend);
    }

    public List<Trend> findByCategory(String category) {
        return findAll().stream()
                .filter(t -> category.equals(t.getCategory()))
                .sorted(Comparator.comparingDouble(Trend::getPopularityScore).reversed())
                .collect(Collectors.toList());
    }

    public void save(Trend trend) {
        if (trend.getCreatedAt() == null) {
            trend.setCreatedAt(Instant.now());
        }
        trend.setUpdatedAt(Instant.now());
        trendTable.putItem(trend);
        log.info("Saved trend: {} (popularity: {})", trend.getTopic(), trend.getPopularityScore());
    }

    public void incrementPopularity(String topic, double increment, String sourceUrl) {
        findByTopic(topic).ifPresent(trend -> {
            trend.setPopularityScore(trend.getPopularityScore() + increment);
            trend.setLatestTimestamp(Instant.now());
            if (sourceUrl != null && !trend.getSourceUrls().contains(sourceUrl)) {
                trend.getSourceUrls().add(sourceUrl);
            }
            trend.setUpdatedAt(Instant.now());
            trendTable.updateItem(trend);
            log.info("Incremented popularity for: {} to {}", topic, trend.getPopularityScore());
        });
    }

    public void delete(String topic) {
        Key key = Key.builder().partitionValue(topic).build();
        trendTable.deleteItem(key);
        log.info("Deleted trend: {}", topic);
    }

    public List<String> getAllTopicNames() {
        return findAll().stream()
                .map(Trend::getTopic)
                .collect(Collectors.toList());
    }
}
