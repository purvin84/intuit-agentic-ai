package com.intuit.marketing.trends.common.service;

import com.intuit.marketing.trends.common.model.AuthConfig;
import com.intuit.marketing.trends.common.model.AuthType;
import com.intuit.marketing.trends.common.model.Source;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;
import software.amazon.awssdk.services.secretsmanager.model.*;

/**
 * Manages authentication tokens via AWS Secrets Manager.
 *
 * Tokens are NEVER stored in DynamoDB. Instead:
 * - On source creation: token → Secrets Manager → secretId stored in DDB
 * - On crawl: secretId → Secrets Manager → actual token in memory only
 * - On source deletion: secret is deleted from Secrets Manager
 *
 * Secret naming convention: trend-source/<url-hash>
 */
@Slf4j
@Service
public class SecretsService {

    private final SecretsManagerClient secretsClient;

    private static final String SECRET_PREFIX = "trend-source/";

    @org.springframework.beans.factory.annotation.Autowired
    public SecretsService(SecretsManagerClient secretsClient) {
        this.secretsClient = secretsClient;
    }

    /** Constructor for non-Spring usage. */
    public SecretsService() {
        this.secretsClient = null; // Auth features disabled when no client
    }

    /**
     * Store a token in Secrets Manager. Returns the secret name for DDB storage.
     */
    public String storeToken(String endpoint, String rawToken) {
        if (secretsClient == null) {
            log.warn("SecretsManager client not available, cannot store token");
            return null;
        }

        String secretName = secretNameFor(endpoint);

        try {
            // Try to update existing secret first
            secretsClient.putSecretValue(PutSecretValueRequest.builder()
                    .secretId(secretName)
                    .secretString(rawToken)
                    .build());
            log.info("Updated existing secret: {}", secretName);
        } catch (ResourceNotFoundException e) {
            // Secret doesn't exist — create it
            secretsClient.createSecret(CreateSecretRequest.builder()
                    .name(secretName)
                    .secretString(rawToken)
                    .description("Auth token for crawl source: " + endpoint)
                    .build());
            log.info("Created new secret: {}", secretName);
        }

        return secretName;
    }

    /**
     * Retrieve the actual token from Secrets Manager.
     */
    public String getToken(String secretId) {
        if (secretsClient == null || secretId == null || secretId.isEmpty()) {
            return null;
        }

        try {
            GetSecretValueResponse response = secretsClient.getSecretValue(
                    GetSecretValueRequest.builder()
                            .secretId(secretId)
                            .build());
            return response.secretString();
        } catch (ResourceNotFoundException e) {
            log.warn("Secret not found: {}", secretId);
            return null;
        } catch (Exception e) {
            log.error("Failed to retrieve secret {}: {}", secretId, e.getMessage());
            return null;
        }
    }

    /**
     * Delete a secret from Secrets Manager.
     */
    public void deleteToken(String secretId) {
        if (secretsClient == null || secretId == null) return;

        try {
            secretsClient.deleteSecret(DeleteSecretRequest.builder()
                    .secretId(secretId)
                    .forceDeleteWithoutRecovery(true)
                    .build());
            log.info("Deleted secret: {}", secretId);
        } catch (ResourceNotFoundException e) {
            log.debug("Secret already deleted: {}", secretId);
        } catch (Exception e) {
            log.warn("Failed to delete secret {}: {}", secretId, e.getMessage());
        }
    }

    /**
     * Resolve a Source's auth configuration into an AuthConfig with the actual token.
     * The token is fetched from Secrets Manager and lives only in memory.
     */
    public AuthConfig resolveAuth(Source source) {
        if (!source.requiresAuth()) {
            return AuthConfig.NONE;
        }

        String token = getToken(source.getAuthSecretId());
        if (token == null) {
            log.warn("Could not resolve token for source: {}", source.getEndpoint());
            return AuthConfig.NONE;
        }

        AuthType type;
        try {
            type = AuthType.valueOf(source.getAuthType());
        } catch (Exception e) {
            type = AuthType.NONE;
        }

        return AuthConfig.builder()
                .authType(type)
                .token(token)
                .headerName(source.getAuthHeaderName())
                .queryParamName(source.getAuthParamName() != null
                        ? source.getAuthParamName() : "access_token")
                .build();
    }

    private String secretNameFor(String endpoint) {
        // Use a hash to create a valid Secrets Manager name from the URL
        String hash = Integer.toHexString(endpoint.hashCode());
        String safeName = endpoint
                .replaceAll("https?://", "")
                .replaceAll("[^a-zA-Z0-9._-]", "_");
        if (safeName.length() > 40) safeName = safeName.substring(0, 40);
        return SECRET_PREFIX + safeName + "-" + hash;
    }
}
