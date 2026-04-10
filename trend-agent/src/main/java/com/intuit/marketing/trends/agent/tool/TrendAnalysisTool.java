package com.intuit.marketing.trends.agent.tool;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intuit.marketing.trends.common.model.Trend;
import com.intuit.marketing.trends.common.model.VectorEmbedding;
import com.intuit.marketing.trends.common.repository.TrendRepository;
import com.intuit.marketing.trends.common.service.BedrockService;
import com.intuit.marketing.trends.common.service.S3Service;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.document.Document;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Identifies marketing trends from vector embeddings stored in S3.
 *
 * Per the original design: "gather all the vector embeddings generated from
 * all the sources and request LLM to identify trends."
 *
 * Reads VectorEmbedding JSONs (containing both the embedding vector and the
 * original text chunk) from S3 via the embeddings_s3_prefix returned by
 * generate_embeddings. Extracts the text chunks and passes them to the LLM
 * for trend identification. Deduplicates against existing topics in DynamoDB.
 */
@Slf4j
@RequiredArgsConstructor
public class TrendAnalysisTool implements AgentTool {

    private final BedrockService bedrockService;
    private final TrendRepository trendRepository;
    private final S3Service s3Service;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public String name() { return "identify_trends"; }

    @Override
    public String description() {
        return "Identifies marketing trends from vector embeddings. Pass ALL the " +
                "embeddings_s3_prefix values returned by generate_embeddings (comma-separated " +
                "if multiple URLs were processed) and the source URLs. The tool reads the " +
                "embedding documents from ALL prefixes, combines the text chunks, passes " +
                "them to the LLM for trend extraction, deduplicates against existing topics, " +
                "and persists to the database.";
    }

    @Override
    public Document inputSchema() {
        return Document.mapBuilder()
                .putString("type", "object")
                .putDocument("properties", Document.mapBuilder()
                        .putDocument("embeddings_s3_prefix", Document.mapBuilder()
                                .putString("type", "string")
                                .putString("description",
                                        "Comma-separated S3 prefixes from generate_embeddings results " +
                                        "(embeddings_s3_prefix fields from ALL processed URLs)")
                                .build())
                        .putDocument("source_urls", Document.mapBuilder()
                                .putString("type", "string")
                                .putString("description", "Comma-separated source URLs")
                                .build())
                        .build())
                .putDocument("required", Document.listBuilder()
                        .addString("embeddings_s3_prefix")
                        .addString("source_urls")
                        .build())
                .build();
    }

    @Override
    public String execute(Document input) {
        var params = input.asMap();
        String embeddingsPrefixStr = params.get("embeddings_s3_prefix").asString();
        String sourceUrlsStr = params.get("source_urls").asString();
        List<String> sourceUrls = Arrays.stream(sourceUrlsStr.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());

        // Split comma-separated prefixes — each URL produces its own prefix
        List<String> prefixes = Arrays.stream(embeddingsPrefixStr.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());

        log.info("identify_trends: reading embeddings from {} prefix(es) for {} source(s)",
                prefixes.size(), sourceUrls.size());

        // Read and combine vector embeddings from ALL prefixes
        List<VectorEmbedding> embeddings = new ArrayList<>();
        for (String prefix : prefixes) {
            try {
                List<VectorEmbedding> batch = s3Service.readEmbeddings(prefix);
                embeddings.addAll(batch);
                log.info("identify_trends: loaded {} chunks from {}", batch.size(), prefix);
            } catch (Exception e) {
                log.warn("Failed to read embeddings from {}: {}", prefix, e.getMessage());
            }
        }

        if (embeddings.isEmpty()) {
            log.warn("No embeddings found across {} prefixes", prefixes.size());
            return "{\"success\":false,\"error\":\"No embeddings found\"}";
        }

        log.info("identify_trends: {} total embedding chunks from {} prefix(es)",
                embeddings.size(), prefixes.size());

        // Extract text chunks from the embeddings for LLM analysis
        String combinedChunks = embeddings.stream()
                .map(VectorEmbedding::getTextChunk)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("\n\n---\n\n"));

        // Truncate for LLM context window
        if (combinedChunks.length() > 15000) {
            combinedChunks = combinedChunks.substring(0, 15000);
        }

        // Get existing topics for deduplication
        List<String> existingTopics = trendRepository.getAllTopicNames();

        String systemPrompt = """
                You are a marketing trend analyst. Analyze the text chunks extracted from
                web content vector embeddings and identify marketing trends.
                For each trend provide:
                1. topic: Concise name (2-5 words)
                2. category: One of [email_marketing, social_media, content_marketing, seo,
                   ai_marketing, ecommerce, branding, analytics, influencer_marketing, video_marketing]
                3. popularity_score: 1-10
                4. summary: 10-12 sentences
                5. related_topics: List of related names

                If a topic matches an existing one below, use the EXACT existing name.
                Return ONLY a JSON array. No explanation, no markdown fences.
                """;

        String existingStr = existingTopics.isEmpty() ? "None yet." : String.join(", ", existingTopics);

        String userPrompt = String.format("""
                EXISTING TOPICS: %s

                TEXT CHUNKS FROM VECTOR EMBEDDINGS (%d chunks from %d sources):
                %s

                Return JSON array:
                [{"topic":"...","category":"...","popularity_score":N,"summary":"...","related_topics":["..."]}]
                """, existingStr, embeddings.size(), sourceUrls.size(), combinedChunks);

        try {
            String response = bedrockService.invokeLlm(systemPrompt, userPrompt);
            String jsonArray = extractJsonArray(response);
            List<Map<String, Object>> trendDataList = objectMapper.readValue(jsonArray, new TypeReference<>() {});

            int created = 0, updated = 0;
            for (Map<String, Object> data : trendDataList) {
                if (processTrend(data, sourceUrls)) created++; else updated++;
            }

            log.info("identify_trends: created={}, updated={} from {} embedding chunks",
                    created, updated, embeddings.size());
            return String.format(
                    "{\"success\":true,\"trends_created\":%d,\"trends_updated\":%d,\"embeddings_analyzed\":%d}",
                    created, updated, embeddings.size());

        } catch (Exception e) {
            log.error("identify_trends failed", e);
            return String.format("{\"success\":false,\"error\":\"%s\"}", e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private boolean processTrend(Map<String, Object> data, List<String> sourceUrls) {
        String topic = (String) data.get("topic");
        if (topic == null || topic.isBlank()) return false;

        String category = (String) data.getOrDefault("category", "general");
        double popularity = data.get("popularity_score") instanceof Number n ? n.doubleValue() : 5.0;
        String summary = (String) data.getOrDefault("summary", "");
        List<String> related = data.get("related_topics") instanceof List<?> l
                ? l.stream().map(Object::toString).collect(Collectors.toList()) : List.of();

        Optional<Trend> existing = trendRepository.findByTopic(topic);
        if (existing.isPresent()) {
            Trend t = existing.get();
            t.setPopularityScore(t.getPopularityScore() + popularity);
            t.setLatestTimestamp(Instant.now());
            t.setSummary(summary);
            Set<String> urls = new LinkedHashSet<>(t.getSourceUrls() != null ? t.getSourceUrls() : List.of());
            urls.addAll(sourceUrls);
            t.setSourceUrls(new ArrayList<>(urls));
            Set<String> rel = new LinkedHashSet<>(t.getRelatedTopics() != null ? t.getRelatedTopics() : List.of());
            rel.addAll(related);
            t.setRelatedTopics(new ArrayList<>(rel));
            trendRepository.save(t);
            return false;
        }

        trendRepository.save(Trend.builder()
                .topic(topic).category(category).popularityScore(popularity).summary(summary)
                .earliestTimestamp(Instant.now()).latestTimestamp(Instant.now())
                .sourceUrls(new ArrayList<>(sourceUrls)).relatedTopics(new ArrayList<>(related))
                .build());
        return true;
    }

    private String extractJsonArray(String text) {
        int s = text.indexOf('['), e = text.lastIndexOf(']');
        return s >= 0 && e > s ? text.substring(s, e + 1) : "[]";
    }
}
