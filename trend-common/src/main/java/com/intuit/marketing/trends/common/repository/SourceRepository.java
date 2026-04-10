package com.intuit.marketing.trends.common.repository;

import com.intuit.marketing.trends.common.model.Source;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.ScanEnhancedRequest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Repository
public class SourceRepository {

    private final DynamoDbTable<Source> sourceTable;

    public SourceRepository(DynamoDbEnhancedClient enhancedClient,
                            @Value("${dynamodb.table.source:TrendSources}") String tableName) {
        this.sourceTable = enhancedClient.table(tableName, TableSchema.fromBean(Source.class));
    }

    public List<Source> findAll() {
        return sourceTable.scan(ScanEnhancedRequest.builder().build())
                .items()
                .stream()
                .collect(Collectors.toList());
    }

    public List<Source> findEnabled() {
        return findAll().stream()
                .filter(Source::isEnabled)
                .collect(Collectors.toList());
    }

    public List<Source> findEligibleForCrawl() {
        return findAll().stream()
                .filter(Source::isEligibleForCrawl)
                .collect(Collectors.toList());
    }

    public Optional<Source> findByEndpoint(String endpoint) {
        Key key = Key.builder().partitionValue(endpoint).build();
        Source source = sourceTable.getItem(key);
        return Optional.ofNullable(source);
    }

    public void save(Source source) {
        if (source.getCreatedAt() == null) {
            source.setCreatedAt(Instant.now());
        }
        source.setUpdatedAt(Instant.now());
        sourceTable.putItem(source);
        log.info("Saved source: {}", source.getEndpoint());
    }

    public void updateLastCrawled(String endpoint) {
        findByEndpoint(endpoint).ifPresent(source -> {
            source.setLastCrawled(Instant.now());
            source.setUpdatedAt(Instant.now());
            sourceTable.updateItem(source);
            log.info("Updated last crawled for: {}", endpoint);
        });
    }

    public void delete(String endpoint) {
        Key key = Key.builder().partitionValue(endpoint).build();
        sourceTable.deleteItem(key);
        log.info("Deleted source: {}", endpoint);
    }
}
