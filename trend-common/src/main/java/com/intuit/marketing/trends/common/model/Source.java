package com.intuit.marketing.trends.common.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;

import java.time.Instant;

/**
 * Represents a configurable crawl source stored in DynamoDB.
 *
 * Authentication tokens are NOT stored here — only a reference (authSecretId)
 * to an AWS Secrets Manager secret. The actual token is resolved at crawl time.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@DynamoDbBean
public class Source {

    private String endpoint;
    private Instant lastCrawled;
    private int crawlFrequencyMinutes;
    private boolean enabled;
    private String category;
    private String name;
    private Instant createdAt;
    private Instant updatedAt;

    // --- Authentication fields ---
    private String authType;        // NONE, BEARER_TOKEN, QUERY_PARAM, CUSTOM_HEADER
    private String authSecretId;    // AWS Secrets Manager secret name (NOT the raw token)
    private String authHeaderName;  // For CUSTOM_HEADER type (e.g. "X-API-Key")
    private String authParamName;   // For QUERY_PARAM type (default: "access_token")

    @DynamoDbPartitionKey
    @DynamoDbAttribute("endpoint")
    public String getEndpoint() { return endpoint; }

    @DynamoDbAttribute("lastCrawled")
    public Instant getLastCrawled() { return lastCrawled; }

    @DynamoDbAttribute("crawlFrequencyMinutes")
    public int getCrawlFrequencyMinutes() { return crawlFrequencyMinutes; }

    @DynamoDbAttribute("enabled")
    public boolean isEnabled() { return enabled; }

    @DynamoDbAttribute("category")
    public String getCategory() { return category; }

    @DynamoDbAttribute("name")
    public String getName() { return name; }

    @DynamoDbAttribute("createdAt")
    public Instant getCreatedAt() { return createdAt; }

    @DynamoDbAttribute("updatedAt")
    public Instant getUpdatedAt() { return updatedAt; }

    @DynamoDbAttribute("authType")
    public String getAuthType() { return authType; }

    @DynamoDbAttribute("authSecretId")
    public String getAuthSecretId() { return authSecretId; }

    @DynamoDbAttribute("authHeaderName")
    public String getAuthHeaderName() { return authHeaderName; }

    @DynamoDbAttribute("authParamName")
    public String getAuthParamName() { return authParamName; }

    public boolean isEligibleForCrawl() {
        if (!enabled) return false;
        if (lastCrawled == null) return true;
        return Instant.now().isAfter(lastCrawled.plusSeconds(crawlFrequencyMinutes * 60L));
    }

    public boolean requiresAuth() {
        return authType != null && !"NONE".equals(authType)
                && authSecretId != null && !authSecretId.isEmpty();
    }
}
