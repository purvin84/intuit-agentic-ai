package com.intuit.marketing.trends.common.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondaryPartitionKey;

import java.time.Instant;
import java.util.List;

/**
 * Represents an identified marketing trend stored in DynamoDB.
 * Trends accumulate popularity over time and track freshness.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@DynamoDbBean
public class Trend {

    private String topic;
    private Instant earliestTimestamp;
    private Instant latestTimestamp;
    private double popularityScore;
    private String category;
    private List<String> sourceUrls;
    private String summary;
    private List<String> relatedTopics;
    private Instant createdAt;
    private Instant updatedAt;

    @DynamoDbPartitionKey
    @DynamoDbAttribute("topic")
    public String getTopic() {
        return topic;
    }

    @DynamoDbAttribute("earliestTimestamp")
    public Instant getEarliestTimestamp() {
        return earliestTimestamp;
    }

    @DynamoDbAttribute("latestTimestamp")
    public Instant getLatestTimestamp() {
        return latestTimestamp;
    }

    @DynamoDbAttribute("popularityScore")
    public double getPopularityScore() {
        return popularityScore;
    }

    @DynamoDbSecondaryPartitionKey(indexNames = "category-index")
    @DynamoDbAttribute("category")
    public String getCategory() {
        return category;
    }

    @DynamoDbAttribute("sourceUrls")
    public List<String> getSourceUrls() {
        return sourceUrls;
    }

    @DynamoDbAttribute("summary")
    public String getSummary() {
        return summary;
    }

    @DynamoDbAttribute("relatedTopics")
    public List<String> getRelatedTopics() {
        return relatedTopics;
    }

    @DynamoDbAttribute("createdAt")
    public Instant getCreatedAt() {
        return createdAt;
    }

    @DynamoDbAttribute("updatedAt")
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public boolean isFresh() {
        return latestTimestamp != null &&
                latestTimestamp.isAfter(Instant.now().minusSeconds(3 * 24 * 3600));
    }
}
