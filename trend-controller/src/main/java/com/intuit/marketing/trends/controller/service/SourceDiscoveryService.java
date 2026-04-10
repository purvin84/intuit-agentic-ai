package com.intuit.marketing.trends.controller.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intuit.marketing.trends.common.model.Source;
import com.intuit.marketing.trends.common.repository.SourceRepository;
import com.intuit.marketing.trends.common.service.BedrockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Uses LLM to discover additional crawl sources beyond the curated list.
 * Implements the 2-pronged approach: curated sources + LLM-suggested sources.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SourceDiscoveryService {

    private final SourceRepository sourceRepository;
    private final BedrockService bedrockService;
    private final ObjectMapper objectMapper;

    private static final int MAX_TOTAL_URLS = 100;

    /**
     * Get the final deduplicated list of URLs to crawl.
     * Merges curated sources with LLM-discovered sources.
     */
    public List<String> discoverUrls() {
        // Step 1: Get curated sources eligible for crawl
        List<Source> eligibleSources = sourceRepository.findEligibleForCrawl();
        Set<String> curatedUrls = eligibleSources.stream()
                .map(Source::getEndpoint)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        log.info("Found {} curated sources eligible for crawl", curatedUrls.size());

        // Step 2: Ask LLM for additional sources
        List<String> llmSuggestedUrls = requestLlmSuggestions(curatedUrls);
        log.info("LLM suggested {} additional URLs", llmSuggestedUrls.size());

        // Step 3: Merge and deduplicate
        Set<String> allUrls = new LinkedHashSet<>(curatedUrls);
        allUrls.addAll(llmSuggestedUrls);

        // Step 4: Cap at MAX_TOTAL_URLS
        List<String> finalUrls = allUrls.stream()
                .limit(MAX_TOTAL_URLS)
                .collect(Collectors.toList());

        log.info("Final URL list: {} URLs (curated: {}, LLM-suggested: {})",
                finalUrls.size(), curatedUrls.size(),
                finalUrls.size() - Math.min(curatedUrls.size(), finalUrls.size()));

        return finalUrls;
    }

    private List<String> requestLlmSuggestions(Set<String> existingUrls) {
        try {
            String systemPrompt = """
                    You are a marketing trend analyst. Your task is to suggest web URLs
                    that would be valuable for identifying current marketing trends.
                    Focus on authoritative marketing blogs, industry publications,
                    social media trend pages, and marketing forums.

                    Return ONLY a JSON array of URL strings. No explanation needed.
                    Each URL must be a valid, publicly accessible web endpoint.
                    Do not suggest URLs that require authentication.
                    """;

            String userPrompt = String.format("""
                    Here are the URLs we already monitor for marketing trends:
                    %s

                    Suggest up to 20 additional URLs that would provide valuable marketing
                    trend data and are NOT in the list above. Focus on:
                    - Marketing industry news sites
                    - Social media trend trackers
                    - Digital marketing forums
                    - Content marketing resources
                    - Email marketing blogs
                    - SEO and SEM trend sources

                    Return as a JSON array of strings, e.g.: ["https://example1.com", "https://example2.com"]
                    """, String.join("\n", existingUrls));

            String response = bedrockService.invokeLlm(systemPrompt, userPrompt);

            // Parse the JSON array from the response
            String jsonArray = extractJsonArray(response);
            List<String> suggestedUrls = objectMapper.readValue(
                    jsonArray, new TypeReference<List<String>>() {});

            // Filter out duplicates with existing URLs
            return suggestedUrls.stream()
                    .filter(url -> !existingUrls.contains(url))
                    .filter(url -> url.startsWith("http"))
                    .distinct()
                    .limit(20)
                    .collect(Collectors.toList());

        } catch (Exception e) {
            log.error("Failed to get LLM URL suggestions", e);
            return List.of();
        }
    }

    private String extractJsonArray(String text) {
        int start = text.indexOf('[');
        int end = text.lastIndexOf(']');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return "[]";
    }
}
