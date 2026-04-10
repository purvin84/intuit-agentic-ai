package com.intuit.marketing.trends.insights.service;

import com.intuit.marketing.trends.common.model.Source;
import com.intuit.marketing.trends.common.repository.SourceRepository;
import com.intuit.marketing.trends.common.service.SecretsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * Service for managing crawl source configuration.
 *
 * Authentication tokens are stored securely in AWS Secrets Manager.
 * Only a reference (authSecretId) is persisted in DynamoDB.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SourceConfigService {

    private final SourceRepository sourceRepository;
    private final SecretsService secretsService;

    public List<Source> getAllSources() {
        // Strip secret references from responses — callers don't need them
        List<Source> sources = sourceRepository.findAll();
        sources.forEach(s -> s.setAuthSecretId(mask(s.getAuthSecretId())));
        return sources;
    }

    public Source getSource(String endpoint) {
        Source source = sourceRepository.findByEndpoint(endpoint).orElse(null);
        if (source != null) {
            source.setAuthSecretId(mask(source.getAuthSecretId()));
        }
        return source;
    }

    /**
     * Create a source. If rawAuthToken is provided in the authSecretId field,
     * store it in Secrets Manager and replace with the secret reference.
     */
    public Source createSource(Source source, String rawAuthToken) {
        source.setCreatedAt(Instant.now());
        source.setUpdatedAt(Instant.now());
        if (source.getCrawlFrequencyMinutes() == 0) {
            source.setCrawlFrequencyMinutes(60);
        }
        if (source.getAuthType() == null) {
            source.setAuthType("NONE");
        }

        // Store token securely in Secrets Manager
        if (rawAuthToken != null && !rawAuthToken.isEmpty()
                && !"NONE".equals(source.getAuthType())) {
            String secretId = secretsService.storeToken(source.getEndpoint(), rawAuthToken);
            source.setAuthSecretId(secretId);
            log.info("Stored auth token in Secrets Manager for: {}", source.getEndpoint());
        }

        sourceRepository.save(source);
        log.info("Created source: {} (authType: {})", source.getEndpoint(), source.getAuthType());

        source.setAuthSecretId(mask(source.getAuthSecretId()));
        return source;
    }

    /**
     * Update a source. If rawAuthToken is provided, update Secrets Manager.
     */
    public Source updateSource(String endpoint, Source updates, String rawAuthToken) {
        Source existing = sourceRepository.findByEndpoint(endpoint)
                .orElseThrow(() -> new RuntimeException("Source not found: " + endpoint));

        if (updates.getName() != null) existing.setName(updates.getName());
        if (updates.getCategory() != null) existing.setCategory(updates.getCategory());
        if (updates.getCrawlFrequencyMinutes() > 0) {
            existing.setCrawlFrequencyMinutes(updates.getCrawlFrequencyMinutes());
        }
        existing.setEnabled(updates.isEnabled());

        // Auth field updates
        if (updates.getAuthType() != null) existing.setAuthType(updates.getAuthType());
        if (updates.getAuthHeaderName() != null) existing.setAuthHeaderName(updates.getAuthHeaderName());
        if (updates.getAuthParamName() != null) existing.setAuthParamName(updates.getAuthParamName());

        // Update token in Secrets Manager if provided
        if (rawAuthToken != null && !rawAuthToken.isEmpty()) {
            String secretId = secretsService.storeToken(endpoint, rawAuthToken);
            existing.setAuthSecretId(secretId);
            log.info("Updated auth token in Secrets Manager for: {}", endpoint);
        }

        existing.setUpdatedAt(Instant.now());
        sourceRepository.save(existing);
        log.info("Updated source: {}", endpoint);

        existing.setAuthSecretId(mask(existing.getAuthSecretId()));
        return existing;
    }

    public void deleteSource(String endpoint) {
        // Delete the Secrets Manager secret if it exists
        sourceRepository.findByEndpoint(endpoint).ifPresent(source -> {
            if (source.getAuthSecretId() != null) {
                secretsService.deleteToken(source.getAuthSecretId());
            }
        });
        sourceRepository.delete(endpoint);
        log.info("Deleted source and auth token: {}", endpoint);
    }

    public Source toggleSource(String endpoint, boolean enabled) {
        Source source = sourceRepository.findByEndpoint(endpoint)
                .orElseThrow(() -> new RuntimeException("Source not found: " + endpoint));
        source.setEnabled(enabled);
        source.setUpdatedAt(Instant.now());
        sourceRepository.save(source);
        log.info("{} source: {}", enabled ? "Enabled" : "Disabled", endpoint);
        source.setAuthSecretId(mask(source.getAuthSecretId()));
        return source;
    }

    /** Mask secret references in API responses. */
    private String mask(String secretId) {
        if (secretId == null || secretId.isEmpty()) return null;
        return "****";
    }
}
