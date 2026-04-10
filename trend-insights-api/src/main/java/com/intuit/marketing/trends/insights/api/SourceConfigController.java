package com.intuit.marketing.trends.insights.api;

import com.intuit.marketing.trends.common.model.Source;
import com.intuit.marketing.trends.insights.service.SourceConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST endpoints for managing crawl source configuration.
 *
 * Auth tokens are passed in the "authToken" JSON field and stored securely
 * in AWS Secrets Manager. They are NEVER returned in API responses.
 */
@RestController
@RequestMapping("/api/v1/sources")
@RequiredArgsConstructor
public class SourceConfigController {

    private final SourceConfigService sourceConfigService;

    @GetMapping
    public ResponseEntity<List<Source>> getAllSources() {
        return ResponseEntity.ok(sourceConfigService.getAllSources());
    }

    @GetMapping("/{endpoint}")
    public ResponseEntity<Source> getSource(@PathVariable String endpoint) {
        Source source = sourceConfigService.getSource(endpoint);
        if (source == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(source);
    }

    /**
     * Create a source.
     * Body example:
     * {
     *   "endpoint": "https://api.twitter.com/2/tweets/search/recent",
     *   "name": "X/Twitter Search",
     *   "authType": "BEARER_TOKEN",
     *   "authToken": "your-bearer-token-here",
     *   "crawlFrequencyMinutes": 30,
     *   "enabled": true
     * }
     *
     * authToken is stored in Secrets Manager and never returned.
     */
    @PostMapping
    public ResponseEntity<Source> createSource(@RequestBody Map<String, Object> body) {
        Source source = mapToSource(body);
        String rawToken = (String) body.get("authToken");
        return ResponseEntity.ok(sourceConfigService.createSource(source, rawToken));
    }

    @PutMapping("/{endpoint}")
    public ResponseEntity<Source> updateSource(
            @PathVariable String endpoint, @RequestBody Map<String, Object> body) {
        Source updates = mapToSource(body);
        String rawToken = (String) body.get("authToken");
        return ResponseEntity.ok(sourceConfigService.updateSource(endpoint, updates, rawToken));
    }

    @DeleteMapping("/{endpoint}")
    public ResponseEntity<Void> deleteSource(@PathVariable String endpoint) {
        sourceConfigService.deleteSource(endpoint);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{endpoint}/toggle")
    public ResponseEntity<Source> toggleSource(
            @PathVariable String endpoint, @RequestBody Map<String, Boolean> body) {
        boolean enabled = body.getOrDefault("enabled", true);
        return ResponseEntity.ok(sourceConfigService.toggleSource(endpoint, enabled));
    }

    private Source mapToSource(Map<String, Object> body) {
        Source source = new Source();
        if (body.get("endpoint") != null) source.setEndpoint((String) body.get("endpoint"));
        if (body.get("name") != null) source.setName((String) body.get("name"));
        if (body.get("category") != null) source.setCategory((String) body.get("category"));
        if (body.get("enabled") != null) source.setEnabled((Boolean) body.get("enabled"));
        if (body.get("crawlFrequencyMinutes") != null) {
            source.setCrawlFrequencyMinutes(((Number) body.get("crawlFrequencyMinutes")).intValue());
        }
        // Auth fields
        if (body.get("authType") != null) source.setAuthType((String) body.get("authType"));
        if (body.get("authHeaderName") != null) source.setAuthHeaderName((String) body.get("authHeaderName"));
        if (body.get("authParamName") != null) source.setAuthParamName((String) body.get("authParamName"));
        // Note: authToken is extracted separately and stored in Secrets Manager
        return source;
    }
}
