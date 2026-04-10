package com.intuit.marketing.trends.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.intuit.marketing.trends.agent.agent.TrendIntelligenceAgent;
import com.intuit.marketing.trends.agent.tool.*;
import com.intuit.marketing.trends.common.repository.SourceRepository;
import com.intuit.marketing.trends.common.repository.TrendRepository;
import com.intuit.marketing.trends.common.service.BedrockService;
import com.intuit.marketing.trends.common.service.S3Service;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.s3.S3Client;

import java.time.Duration;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Standalone runner to test the AI Agent locally without Lambda/SQS.
 *
 * Usage:
 *   # After building: mvn clean package -DskipTests
 *
 *   # Test with a single URL:
 *   java -cp trend-agent/target/trend-agent-1.0.0-SNAPSHOT.jar \
 *     com.intuit.marketing.trends.agent.LocalAgentRunner \
 *     https://blog.hubspot.com/marketing
 *
 *   # Test with multiple URLs:
 *   java -cp trend-agent/target/trend-agent-1.0.0-SNAPSHOT.jar \
 *     com.intuit.marketing.trends.agent.LocalAgentRunner \
 *     https://blog.hubspot.com/marketing \
 *     https://neilpatel.com/blog
 *
 *   # No args = default test URL:
 *   java -cp trend-agent/target/trend-agent-1.0.0-SNAPSHOT.jar \
 *     com.intuit.marketing.trends.agent.LocalAgentRunner
 *
 * Environment variables:
 *   AWS_REGION           (default: us-east-1)
 *   BEDROCK_MODEL_ID     (default: amazon.nova-pro-v1:0)
 *   S3_BUCKET_DATA       (default: trend-intelligence-data-<account>)
 *   S3_BUCKET_VECTORS    (default: trend-intelligence-vectors-<account>)
 */
public class LocalAgentRunner {

    private static final String DEFAULT_URL = "https://blog.hubspot.com/marketing";

    public static void main(String[] args) {
        // Suppress Selenium CDP version warnings
        java.util.logging.Logger.getLogger("org.openqa.selenium").setLevel(java.util.logging.Level.SEVERE);

        List<String> urls = parseUrls(args);

        String region = env("AWS_REGION", "us-east-1");
        String modelId = env("BEDROCK_MODEL_ID", "amazon.nova-pro-v1:0");

        System.out.println("==============================================");
        System.out.println(" Trend Intelligence Agent — Local Test Runner");
        System.out.println("==============================================");
        System.out.println("Region:  " + region);
        System.out.println("Model:   " + modelId);
        System.out.println("URLs:    " + urls.size());
        urls.forEach(u -> System.out.println("  - " + u));
        System.out.println();

        // --- AWS clients ---
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        DynamoDbClient ddbClient = DynamoDbClient.builder().region(Region.of(region)).build();
        DynamoDbEnhancedClient enhancedClient = DynamoDbEnhancedClient.builder()
                .dynamoDbClient(ddbClient).build();
        S3Client s3Client = S3Client.builder().region(Region.of(region)).build();
        BedrockRuntimeClient bedrockClient = BedrockRuntimeClient.builder()
                .region(Region.of(region))
                .httpClient(ApacheHttpClient.builder()
                        .socketTimeout(Duration.ofMinutes(5))
                        .connectionTimeout(Duration.ofSeconds(10))
                        .build())
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallTimeout(Duration.ofMinutes(10))
                        .apiCallAttemptTimeout(Duration.ofMinutes(5))
                        .build())
                .build();

        // --- Services ---
        S3Service s3Service = new S3Service(s3Client, objectMapper);
        BedrockService bedrockService = new BedrockService(bedrockClient, objectMapper);
        SourceRepository sourceRepo = new SourceRepository(enhancedClient, "TrendSources");
        TrendRepository trendRepo = new TrendRepository(enhancedClient, "TrendTopics");
        com.intuit.marketing.trends.common.repository.CrawlDedupRepository dedupRepo =
                new com.intuit.marketing.trends.common.repository.CrawlDedupRepository(enhancedClient, "CrawlContentDedup");

        // --- Register tools ---
        ToolRegistry registry = new ToolRegistry();
        software.amazon.awssdk.services.secretsmanager.SecretsManagerClient secretsClient =
                software.amazon.awssdk.services.secretsmanager.SecretsManagerClient.builder()
                        .region(Region.of(region)).build();
        com.intuit.marketing.trends.common.service.SecretsService secretsService =
                new com.intuit.marketing.trends.common.service.SecretsService(secretsClient);
        registry.register(new WebCrawlTool(s3Service, dedupRepo, sourceRepo, secretsService));
        registry.register(new EmbeddingTool(bedrockService, s3Service));
        registry.register(new TrendAnalysisTool(bedrockService, trendRepo, s3Service));
        registry.register(new SourceUpdaterTool(sourceRepo));

        // --- Create and run agent ---
        TrendIntelligenceAgent agent = new TrendIntelligenceAgent(
                bedrockClient, registry, modelId);

        String urlList = urls.stream()
                .map(u -> "  - " + u)
                .collect(Collectors.joining("\n"));

        String prompt = String.format("""
                Process the following %d URL(s) for marketing trend intelligence.
                For each URL, crawl it, store the markdown, generate embeddings,
                and update the source record. After all URLs are processed,
                retrieve existing trends, identify new/updated trends from the
                crawled content, and persist them.

                URLs to process:
                %s
                """, urls.size(), urlList);

        System.out.println("Invoking agent...");
        System.out.println();

        long start = System.currentTimeMillis();
        String result = agent.run(prompt);
        long elapsed = System.currentTimeMillis() - start;

        System.out.println();
        System.out.println("==============================================");
        System.out.println(" Agent Result");
        System.out.println("==============================================");
        System.out.println(result);
        System.out.println();
        System.out.printf("Completed in %.1f seconds%n", elapsed / 1000.0);
        System.out.println();
        System.out.println("Verify trends in DynamoDB:");
        System.out.println("  aws dynamodb scan --table-name TrendTopics --region " + region);
    }

    /**
     * Parse URLs from args. Supports:
     *   --file urls.txt      (one URL per line, no shell escaping needed)
     *   url1 url2 url3       (quote URLs with & in the shell)
     *   (no args)            (uses DEFAULT_URL)
     */
    private static List<String> parseUrls(String[] args) {
        if (args.length == 0) return List.of(DEFAULT_URL);

        if (args.length >= 2 && "--file".equals(args[0])) {
            try {
                return java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[1])).stream()
                        .map(String::trim)
                        .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                        .collect(java.util.stream.Collectors.toList());
            } catch (java.io.IOException e) {
                System.err.println("Cannot read URL file: " + args[1] + " — " + e.getMessage());
                System.exit(1);
                return List.of();
            }
        }

        return Arrays.asList(args);
    }

    private static String env(String key, String defaultValue) {
        String v = System.getenv(key);
        return v != null && !v.isEmpty() ? v : defaultValue;
    }
}
