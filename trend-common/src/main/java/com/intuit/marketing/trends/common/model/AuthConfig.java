package com.intuit.marketing.trends.common.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Resolved authentication configuration passed through the crawl pipeline.
 * Contains the actual token (fetched from Secrets Manager at crawl time).
 * This object is NEVER persisted — it lives only in memory during a crawl.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthConfig {

    private AuthType authType;
    private String token;           // Actual token value (resolved from Secrets Manager)
    private String headerName;      // For CUSTOM_HEADER type (e.g. "X-API-Key")
    private String queryParamName;  // For QUERY_PARAM type (default: "access_token")

    public static final AuthConfig NONE = AuthConfig.builder()
            .authType(AuthType.NONE)
            .build();

    public boolean requiresAuth() {
        return authType != null && authType != AuthType.NONE && token != null && !token.isEmpty();
    }
}
